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
