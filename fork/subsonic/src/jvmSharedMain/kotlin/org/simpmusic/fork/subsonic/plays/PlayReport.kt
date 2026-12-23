/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
