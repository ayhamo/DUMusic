/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.store

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/** Reads what an older or newer version of the app wrote, too. */
internal val StoreJson = Json { ignoreUnknownKeys = true }

/** Small things kept as JSON under a name. */
class Notes(private val database: SpotifyDatabase) {
    suspend fun <T> get(name: String, type: KSerializer<T>): T? =
        database.read { query("SELECT json FROM note WHERE name = ?", name) { it.getText(0) } }
            .firstOrNull()
            ?.let { StoreJson.decodeFromString(type, it) }

    suspend fun <T> put(name: String, type: KSerializer<T>, value: T) {
        val json = StoreJson.encodeToString(type, value)
        database.change { run("INSERT OR REPLACE INTO note (name, json) VALUES (?, ?)", name, json) }
    }

    suspend fun remove(vararg names: String) = database.change {
        names.forEach { run("DELETE FROM note WHERE name = ?", it) }
    }

    /** Removes every note whose name starts with [start]. */
    suspend fun removeAll(start: String) = database.change {
        run("DELETE FROM note WHERE substr(name, 1, ?) = ?", start.length, start)
    }
}
