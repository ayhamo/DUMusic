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
