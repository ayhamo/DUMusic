/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
package org.simpmusic.fork.spotify.sync

import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.model.YouTubeSong

/**
 * The user's YouTube Music account. Every function throws when it can't do its job; an empty or partial answer must
 * never stand in for a failure. Playlist ids are without "VL".
 */
interface YouTubeAccount {
    /** Tells the signed-in account and channel apart from others. Null when nobody is signed in or it can't be told. */
    suspend fun channel(): String?

    suspend fun likedSongs(): Listing<YouTubeSong>

    suspend fun like(videoIds: List<String>)

    suspend fun unlike(videoIds: List<String>)

    /** The playlists the user made and can change, without liked songs. */
    suspend fun playlists(): Listing<YouTubePlaylist>

    /** Null only when YouTube Music says the playlist doesn't exist. */
    suspend fun playlistSongs(id: String): Listing<YouTubeSong>?

    /** A private, empty playlist; returns its id. */
    suspend fun createPlaylist(name: String): String

    suspend fun renamePlaylist(id: String, name: String)

    suspend fun addToPlaylist(id: String, videoIds: List<String>)

    /** Every occurrence of each. */
    suspend fun removeFromPlaylist(id: String, videoIds: List<String>)
}

data class YouTubePlaylist(val id: String, val name: String)
