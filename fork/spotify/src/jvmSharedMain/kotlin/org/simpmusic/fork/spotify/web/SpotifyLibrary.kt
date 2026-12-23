/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.web

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.simpmusic.fork.spotify.model.SpotifyPlaylist
import org.simpmusic.fork.spotify.model.SpotifySong

/** The signed-in user's playlists and Liked Songs. It only reads, and needs neither Premium nor a developer app. */
class SpotifyLibrary(private val player: WebPlayer) {
    /** Liked Songs first, then every playlist in the user's library, also the followed ones. */
    suspend fun playlists(): List<SpotifyPlaylist> {
        val playlists = ArrayList<SpotifyPlaylist>()
        pages { offset -> WebPlayerAnswers.playlists(player.query(StoredQuery.Library, libraryPage(offset))) }
            .collect { playlists += it }
        return listOf(LikedSongs) + playlists.distinctBy { it.id }
    }

    /** The songs of a playlist or of [SpotifyPlaylist.LIKED_SONGS], one page after the other. */
    fun songs(playlistId: String): Flow<List<SpotifySong>> = pages { offset ->
        if (playlistId == SpotifyPlaylist.LIKED_SONGS) {
            WebPlayerAnswers.likedSongs(player.query(StoredQuery.LikedSongs, likedSongsPage(offset)))
        } else {
            WebPlayerAnswers.playlistSongs(player.query(StoredQuery.Playlist, playlistPage(playlistId, offset)))
        }
    }

    private fun <T> pages(read: suspend (offset: Int) -> WebPage<T>): Flow<List<T>> = flow {
        var offset = 0
        do {
            val page = read(offset)
            emit(page.items)
            offset += page.rows
        } while (page.rows > 0 && offset < page.total)
    }

    private companion object {
        val LikedSongs = SpotifyPlaylist(
            id = SpotifyPlaylist.LIKED_SONGS,
            name = "Liked Songs",
            imageUrl = "https://misc.scdn.co/liked-songs/liked-songs-640.png",
        )
    }
}
