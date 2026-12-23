/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
