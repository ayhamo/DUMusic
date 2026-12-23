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
package org.simpmusic.fork.subsonic.plays

import kotlinx.serialization.Serializable

/** A finished play that still has to reach the server. A song started at one moment is one play, however often it is added. */
@Serializable
data class PlayReport(
    /** Whose play it is, see [PlayReportTarget.account]. */
    val account: String,
    val songId: String,
    val startedAtMs: Long,
    /** Sent at least once without a clear answer, so the server may already have it. */
    val tried: Boolean = false,
    /** How often the server said no. */
    val refusals: Int = 0,
) {
    internal val key: String get() = "$account|$songId|$startedAtMs"
}
