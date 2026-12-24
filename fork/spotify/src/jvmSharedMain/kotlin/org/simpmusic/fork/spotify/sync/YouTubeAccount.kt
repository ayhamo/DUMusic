/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.sync

import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.model.YouTubeSong
import java.io.IOException

/**
 * The user's YouTube Music account. Every function throws when it can't do its job; an empty or partial answer must
 * never stand in for a failure. Playlist ids are without "VL". Songs are changed one by one, and what is called
 * `before` is called ahead of each: it throws when no more may be changed.
 */
interface YouTubeAccount {
    /** Tells the signed-in account and channel apart from others. Null when nobody is signed in or it can't be told. */
    suspend fun channel(): String?

    suspend fun likedSongs(): Listing<YouTubeSong>

    suspend fun like(videoIds: List<String>, before: suspend () -> Unit = {})

    suspend fun unlike(videoIds: List<String>, before: suspend () -> Unit = {})

    /** The playlists the user made and can change, without liked songs. */
    suspend fun playlists(): Listing<YouTubePlaylist>

    /** Null only when YouTube Music says the playlist doesn't exist. */
    suspend fun playlistSongs(id: String): Listing<YouTubeSong>?

    /** A private, empty playlist; returns its id. */
    suspend fun createPlaylist(name: String): String

    suspend fun renamePlaylist(id: String, name: String)

    suspend fun addToPlaylist(id: String, videoIds: List<String>, before: suspend () -> Unit = {})

    /** Every occurrence of each. */
    suspend fun removeFromPlaylist(id: String, videoIds: List<String>, before: suspend () -> Unit = {})
}

/** YouTube Music answered that it won't take this very song. */
class SongRefused : IOException("YouTube Music refused a song")

data class YouTubePlaylist(val id: String, val name: String)
