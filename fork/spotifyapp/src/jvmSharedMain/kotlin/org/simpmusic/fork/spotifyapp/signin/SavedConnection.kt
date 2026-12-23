/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.signin

import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.flow.first
import org.simpmusic.fork.spotify.developer.Connection
import org.simpmusic.fork.spotify.developer.ConnectionStore
import org.simpmusic.fork.spotifyapp.store.StoreJson

/** Keeps the connection's tokens where SimpMusic keeps its sign-ins: in the app's private settings. */
class SavedConnection(private val settings: DataStoreManager) : ConnectionStore {
    override suspend fun load(): Connection? =
        settings.getString(KEY).first()?.ifEmpty { null }?.let { StoreJson.decodeFromString(Connection.serializer(), it) }

    override suspend fun save(connection: Connection?) =
        settings.putString(KEY, connection?.let { StoreJson.encodeToString(Connection.serializer(), it) }.orEmpty())

    private companion object {
        const val KEY = "fork_spotify_connection"
    }
}
