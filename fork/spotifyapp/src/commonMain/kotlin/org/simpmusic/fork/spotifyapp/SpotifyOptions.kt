/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
