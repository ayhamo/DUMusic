/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.web

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.model.SpotifyPlaylist
import org.simpmusic.fork.spotify.model.SpotifySong

/** The signed-in user's playlists and Liked Songs. It only reads, and needs neither Premium nor a developer app. */
class SpotifyLibrary(private val player: WebPlayer, private val pause: suspend (ms: Long) -> Unit = { delay(it) }) {
    /** Liked Songs first, then every playlist in the user's library, also the followed ones. */
    suspend fun playlists(): List<SpotifyPlaylist> {
        val playlists = ArrayList<SpotifyPlaylist>()
        pages { offset -> WebPlayerAnswers.playlists(player.query(StoredQuery.Library, libraryPage(offset))) }
            .collect { playlists += it }
        return listOf(LikedSongs) + playlists.distinctBy { it.id }
    }

    /**
     * The songs of a playlist or of [SpotifyPlaylist.LIKED_SONGS], one page after the other.
     *
     * @param onCut the list ended before its own total: what came is only its beginning.
     */
    fun songs(playlistId: String, onCut: (SpotifyException.CutShort) -> Unit = {}): Flow<List<SpotifySong>> = pages(onCut) { offset ->
        if (playlistId == SpotifyPlaylist.LIKED_SONGS) {
            WebPlayerAnswers.likedSongs(player.query(StoredQuery.LikedSongs, likedSongsPage(offset)))
        } else {
            WebPlayerAnswers.playlistSongs(player.query(StoredQuery.Playlist, playlistPage(playlistId, offset)))
        }
    }

    private fun <T> pages(onCut: (SpotifyException.CutShort) -> Unit = {}, read: suspend (offset: Int) -> WebPage<T>): Flow<List<T>> = flow {
        var offset = 0
        do {
            val page = pageAt(offset, read)
            // Said before the page goes on, so whoever shows it knows already.
            if (page.rows == 0 && offset < page.total) onCut(SpotifyException.CutShort(offset, page.total))
            emit(page.items)
            offset += page.rows
        } while (page.rows > 0 && offset < page.total)
    }

    /** Spotify now and then answers with an empty page in the middle of a list: that one is asked for again. */
    private suspend fun <T> pageAt(offset: Int, read: suspend (offset: Int) -> WebPage<T>): WebPage<T> {
        var page = read(offset)
        for (wait in AGAIN_AFTER_MS) {
            if (page.rows > 0 || offset >= page.total) break
            pause(wait)
            page = read(offset)
        }
        return page
    }

    private companion object {
        val AGAIN_AFTER_MS = longArrayOf(500, 1_000, 2_000)

        val LikedSongs = SpotifyPlaylist(
            id = SpotifyPlaylist.LIKED_SONGS,
            name = "Liked Songs",
            imageUrl = "https://misc.scdn.co/liked-songs/liked-songs-640.png",
        )
    }
}
