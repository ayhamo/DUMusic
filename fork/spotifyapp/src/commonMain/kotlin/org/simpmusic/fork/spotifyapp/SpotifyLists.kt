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
package org.simpmusic.fork.spotifyapp

import com.maxrave.domain.data.model.browse.album.Track
import kotlinx.coroutines.flow.Flow

data class SpotifyListInfo(
    val id: String,
    val name: String,
    val owner: String? = null,
    val imageUrl: String? = null,
    val isLikedSongs: Boolean = false,
)

/** A song of a Spotify playlist and what is known of it on YouTube Music. */
data class SpotifyRow(
    val title: String,
    val artists: String,
    val imageUrl: String?,
    val found: Found,
    /** What plays: the match, or the best guess. */
    val track: Track?,
    /** For [SpotifyLists.correct]. Null for a song without an artist, which can't be looked up. */
    val key: String?,
)

enum class Found { Looking, Sure, Guess, Missing }

/** The user's Spotify playlists, Liked Songs and mixes, playable. Failures are a [SpotifyTrouble]. */
interface SpotifyLists {
    /** Liked Songs first. */
    suspend fun playlists(): List<SpotifyListInfo>

    /** What Spotify makes for the user: Discover Weekly, Daily Mixes… */
    suspend fun mixes(): List<SpotifyListInfo>

    /** The rows as they arrive, then again as their songs are found. */
    fun open(id: String): Flow<List<SpotifyRow>>

    /** Up to three results the search found for the song. */
    suspend fun suggestions(key: String): List<Track>

    suspend fun search(query: String): List<Track>

    /** The user's choice for this song, everywhere and in the imported history. Null: YouTube Music doesn't have it. */
    suspend fun correct(key: String, track: Track?)
}

/** What went wrong, as far as the user can do something about it. */
class SpotifyTrouble(val kind: Kind) : Exception(kind.name) {
    enum class Kind { SignedOut, TooManyRequests, Offline, Other }
}
