/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.links

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.PageJudge
import org.simpmusic.fork.spotify.match.SongKey
import org.simpmusic.fork.spotify.match.SongMatch
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.YouTubeAlbum
import org.simpmusic.fork.spotify.match.matched
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotifyapp.LinkKind
import org.simpmusic.fork.spotifyapp.LinkService
import org.simpmusic.fork.spotifyapp.LinkTarget
import org.simpmusic.fork.spotifyapp.LinkedSongs
import org.simpmusic.fork.spotifyapp.MusicLink
import org.simpmusic.fork.spotifyapp.MusicLinks
import org.simpmusic.fork.spotifyapp.lists.orTrouble
import org.simpmusic.fork.spotifyapp.lists.toRow
import org.simpmusic.fork.spotifyapp.lists.trouble

/** YouTube Music's search for albums and artists. Throws when it couldn't be asked. */
internal interface PageSearch {
    suspend fun albums(query: String): List<YouTubeAlbum>

    suspend fun artists(query: String): List<YouTubeArtist>
}

/**
 * Reads what a link shows to everyone and finds it on YouTube Music.
 *
 * Opening Spotify and Apple Music links comes from Metrolist (GPL-3.0); the matching is the one of the Spotify playlists.
 */
internal class PublicLinks(
    private val pages: PublicPages,
    private val matcher: SongMatcher,
    private val search: PageSearch,
    /** All songs of a Spotify playlist through the user's sign-in, or null without one. */
    private val wholePlaylist: suspend (id: String) -> Flow<List<SpotifySong>>?,
) : MusicLinks {
    /** The page read last: the list screen asks for what [open] has just read. */
    @Volatile
    private var last: Pair<MusicLink, LinkedPage>? = null

    override suspend fun open(link: MusicLink): LinkTarget = orTrouble { withContext(Dispatchers.Default) { find(link) } }

    private suspend fun find(link: MusicLink): LinkTarget {
        val real = if (link.kind == LinkKind.Short) pages.follow(link) ?: return LinkTarget.Missing else link
        if (real.kind == LinkKind.Other) return LinkTarget.Unsupported
        val page = read(real) ?: return LinkTarget.Missing
        last = real to page
        return when (real.kind) {
            LinkKind.Song -> song(real, page)
            LinkKind.Album -> album(page)?.let { LinkTarget.Album(it.browseId) } ?: LinkTarget.Songs(real, page.name)
            LinkKind.Artist -> artist(page)?.channelId?.let(LinkTarget::Artist) ?: LinkTarget.NotFound(page.name)
            LinkKind.Playlist -> LinkTarget.Songs(real, page.name)
            LinkKind.Short, LinkKind.Other -> LinkTarget.Unsupported
        }
    }

    private suspend fun song(link: MusicLink, page: LinkedPage): LinkTarget {
        val match = page.songs.firstOrNull()?.let { match(it) }
        return when {
            match?.certainty == Certainty.Sure && match.song != null -> LinkTarget.Song(match.song!!.videoId)
            // Only a guess: the list shows it with a button to check it.
            match?.certainty == Certainty.Unsure -> LinkTarget.Songs(link, page.name)
            else -> LinkTarget.NotFound((listOf(page.name) + page.artists).joinToString(" – "))
        }
    }

    private suspend fun album(page: LinkedPage): YouTubeAlbum? {
        val query = "${PageJudge.withoutKind(page.name)} ${page.artists.firstOrNull().orEmpty()}".trim()
        return PageJudge.album(page.name, page.artists, search.albums(query))
    }

    /** Through a song that surely is theirs, because two artists can have one name. By the name alone only when it is the only one. */
    private suspend fun artist(page: LinkedPage): YouTubeArtist? {
        page.songs.take(SONGS_TO_TRY).forEach { song ->
            val match = match(song)
            val artist = match?.song?.artists?.firstOrNull { it.channelId != null && PageJudge.isSameArtist(page.name, it) }
            if (artist != null && match?.certainty == Certainty.Sure) return artist
        }
        return PageJudge.artist(page.name, search.artists(page.name))
    }

    private suspend fun match(song: SpotifySong): SongMatch? {
        val key = SongKey.of(song)
        matcher.remember(listOf(song))
        matcher.findDue(listOf(key), limit = 1)
        return matcher.get(listOf(key))[key]
    }

    override fun songs(link: MusicLink): Flow<LinkedSongs> = flow {
        var complete = true
        val everyones = flow {
            val page = last?.takeIf { it.first == link }?.second ?: checkNotNull(read(link)) { "The page is gone" }
            complete = page.complete
            emit(page.songs)
        }
        val whole = if (link.service == LinkService.Spotify && link.kind == LinkKind.Playlist) wholePlaylist(link.id) else null
        var started = false
        val songs = whole?.onEach { started = true }?.catch { if (started) throw it else emitAll(everyones) } ?: everyones
        emitAll(matcher.matched(songs).map { rows -> LinkedSongs(rows.map { it.toRow() }, complete) })
    }.catch { throw trouble(it) }.flowOn(Dispatchers.Default)

    private suspend fun read(link: MusicLink): LinkedPage? = when (link.service) {
        LinkService.Spotify -> pages.read(link.address.replace("open.spotify.com/", "open.spotify.com/embed/"))?.let(::readSpotifyPage)
        LinkService.AppleMusic ->
            if (link.kind == LinkKind.Playlist) {
                // Without a name before the id the site answers with a redirect.
                pages.read("https://music.apple.com/${link.country}/playlist/x/${link.id}")?.let(::readApplePlaylist)
            } else {
                val songs = when (link.kind) {
                    LinkKind.Album -> "&entity=song&limit=200"
                    LinkKind.Artist -> "&entity=song&limit=$SONGS_TO_TRY"
                    else -> ""
                }
                pages.read("https://itunes.apple.com/lookup?id=${link.id}&country=${link.country}$songs")?.let(::readAppleLookup)
            }
    }

    private companion object {
        const val SONGS_TO_TRY = 3
    }
}
