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

import org.simpmusic.fork.subsonic.api.AnnotationApi
import org.simpmusic.fork.subsonic.api.BrowsingApi
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

internal class ServerPlayReports(
    override val account: String,
    private val annotations: AnnotationApi,
    private val browsing: BrowsingApi,
) : PlayReportTarget {
    override suspend fun report(play: PlayReport) = annotations.played(play.songId, play.startedAtMs)

    /**
     * The server keeps only a song's latest play. One later than this one can hide whether this one
     * arrived; it then counts as arrived, because a play missing is better than a play counted twice.
     */
    override suspend fun hasCounted(play: PlayReport): Boolean {
        val latest = browsing.song(play.songId).played?.let(::epochMillis) ?: return false
        return latest > play.startedAtMs - ONE_SECOND // some servers drop the milliseconds
    }

    private fun epochMillis(date: String): Long? = try {
        OffsetDateTime.parse(date).toInstant().toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }

    private companion object {
        const val ONE_SECOND = 1_000
    }
}
