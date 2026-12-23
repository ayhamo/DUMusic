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
