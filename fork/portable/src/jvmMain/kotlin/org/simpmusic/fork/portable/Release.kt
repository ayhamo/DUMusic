/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.portable

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The newest version, as `update.json` beside the release's zip describes it (`windows/make-portable.ps1` writes it). */
@Serializable
data class Release(
    val build: Int,
    val version: String,
    /** The zip, relative to `update.json` or a full address. */
    val file: String,
    val size: Long,
    val sha256: String,
) {
    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun parse(text: String): Release = json.decodeFromString(text)
    }
}
