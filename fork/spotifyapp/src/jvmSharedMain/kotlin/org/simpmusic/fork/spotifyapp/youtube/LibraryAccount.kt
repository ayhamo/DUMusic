/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.youtube

import com.maxrave.kotlinytmusicscraper.models.response.BrowseResponse
import io.ktor.client.plugins.ClientRequestException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.model.YouTubeSong
import org.simpmusic.fork.spotify.sync.SongRefused
import org.simpmusic.fork.spotify.sync.YouTubeAccount
import org.simpmusic.fork.spotify.sync.YouTubePlaylist
import java.io.IOException

/**
 * The signed-in YouTube Music account, for the sync. A list is [Listing.complete] only when every page came and was
 * understood, because the sync takes a song missing from a complete list for one the user took away. It is
 * [Listing.counted] only when YouTube Music's own count of songs says the same.
 */
class LibraryAccount(
    private val calls: YouTubeCalls,
    private val signedInAs: suspend () -> String?,
    private val pause: suspend () -> Unit = { delay(300) },
) : YouTubeAccount {
    override suspend fun channel(): String? = signedInAs()

    override suspend fun likedSongs(): Listing<YouTubeSong> {
        val songs = rows(ask { calls.page("VLLM") })
        // Near the most it shows, a new like pushes an old one out of the list without the user having done anything.
        return Listing(songs.items.map { it.song }, songs.complete && songs.items.size < LIKES_LIMIT, songs.counted)
    }

    override suspend fun like(videoIds: List<String>, before: suspend () -> Unit) = each(videoIds, before) { calls.like(it) }

    override suspend fun unlike(videoIds: List<String>, before: suspend () -> Unit) = each(videoIds, before) { calls.unlike(it) }

    override suspend fun playlists(): Listing<YouTubePlaylist> {
        val listed = list(ask { calls.page("FEmusic_liked_playlists") }, BrowseResponse::firstPlaylists, BrowseResponse::nextPlaylists)
        // The library doesn't tell the user's own playlists from saved ones; their pages do. A few at a time: these only read.
        val candidates = listed.items.distinctBy { it.id }
        val some = Semaphore(PAGES_AT_ONCE)
        val editable = coroutineScope {
            candidates.map { playlist -> async { some.withPermit { pageOf(playlist.id)?.isEditable() == true } } }.awaitAll()
        }
        return Listing(candidates.filterIndexed { index, _ -> editable[index] }, listed.complete)
    }

    override suspend fun playlistSongs(id: String): Listing<YouTubeSong>? {
        val songs = rows(pageOf(id) ?: return null)
        return Listing(songs.items.map { it.song }, songs.complete, songs.counted)
    }

    override suspend fun createPlaylist(name: String): String = ask { calls.create(name) }

    override suspend fun renamePlaylist(id: String, name: String) = ask { calls.rename(id, name) }

    override suspend fun addToPlaylist(id: String, videoIds: List<String>, before: suspend () -> Unit) =
        each(videoIds, before) { calls.add(id, it) }

    override suspend fun removeFromPlaylist(id: String, videoIds: List<String>, before: suspend () -> Unit) {
        val wanted = videoIds.toSet()
        val listed = rows(pageOf(id) ?: return)
        // A song on a page that didn't come would stay and still be noted as taken away.
        if (!listed.complete) throw IOException("not the whole playlist")
        val rows = listed.items.filter { it.song.videoId in wanted }
        each(rows, before) { row -> calls.remove(id, row.song.videoId, row.setVideoId ?: throw IOException("a song without its place in the playlist")) }
    }

    /** Null when YouTube Music says it doesn't exist. */
    private suspend fun pageOf(id: String): BrowseResponse? = ask {
        try {
            calls.page("VL$id")
        } catch (e: ClientRequestException) {
            if (e.response.status.value == 404) null else throw e
        }
    }

    private suspend fun rows(first: BrowseResponse) = list(first, BrowseResponse::firstRows, BrowseResponse::nextRows)
        .let { it.copy(counted = first.countsRows(it.items.size)) }

    private suspend fun <T> list(first: BrowseResponse, read: BrowseResponse.() -> Page<T>, readNext: BrowseResponse.() -> Page<T>): Listing<T> {
        val seen = HashSet<String>()
        var page = first.read()
        val items = page.items.toMutableList()
        while (page.readable) {
            val token = page.next ?: return Listing(items, complete = true)
            if (!seen.add(token)) break // it would go round forever
            page = try {
                ask { calls.nextPage(token) }.readNext()
            } catch (_: IOException) {
                break
            }
            items += page.items
        }
        return Listing(items, complete = false)
    }

    private suspend fun <T> each(items: List<T>, before: suspend () -> Unit, change: suspend (T) -> Unit) = items.forEachIndexed { index, item ->
        if (index > 0) pause()
        before()
        ask {
            try {
                change(item)
            } catch (e: ClientRequestException) {
                throw if (e.response.status.value in AboutTheSong) SongRefused() else e
            }
        }
    }

    /** All failures as one kind, which costs the sync the list and not the run. Their text could name the request, so it is dropped. */
    private suspend fun <T> ask(request: suspend () -> T): T = try {
        request()
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        throw IOException("YouTube Music: ${e.javaClass.simpleName}")
    }

    private companion object {
        /** YouTube Music shows about 5,000 likes, and leaves out those it can't play. */
        const val LIKES_LIMIT = 4_500

        const val PAGES_AT_ONCE = 4

        /** Not 401, 403 or 429, which are about the account or how often it asks. */
        val AboutTheSong = setOf(400, 404, 409, 422)
    }
}
