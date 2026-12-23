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

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** What of Spotify the app shows. Both ask Spotify, so both start off, and neither is on while signed out. */
class SpotifyOptions(private val store: DataStoreManager) {
    val signedIn: Flow<Boolean> = store.spdc.map { it.isNotEmpty() }.distinctUntilChanged()

    /** Spotify's playlists in Library. */
    val playlists: Flow<Boolean> = switch(PLAYLISTS)

    /** "Made for you" on Home. */
    val mixes: Flow<Boolean> = switch(MIXES)

    suspend fun setPlaylists(on: Boolean) = store.putString(PLAYLISTS, on.toString())

    suspend fun setMixes(on: Boolean) = store.putString(MIXES, on.toString())

    private fun switch(key: String) =
        combine(signedIn, store.getString(key)) { signedIn, value -> signedIn && value == "true" }.distinctUntilChanged()

    private companion object {
        const val PLAYLISTS = "fork_spotify_playlists"
        const val MIXES = "fork_spotify_mixes"
    }
}
