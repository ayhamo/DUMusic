/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import com.maxrave.domain.data.entities.DownloadState
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.extension.now
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ReportDownloadStateTest {
    private var reads = 0
    private var writes = 0
    private val finished = mutableListOf<String>()

    private fun song(
        state: Int,
        dated: Boolean = true,
    ) = SongEntity(
        videoId = "a",
        duration = "",
        durationSeconds = 0,
        isAvailable = true,
        isExplicit = false,
        likeStatus = "",
        title = "a",
        videoType = "",
        category = null,
        resultType = null,
        downloadState = state,
        downloadedAt = if (dated) now() else null,
    )

    private suspend fun report(
        state: Int,
        stored: SongEntity?,
    ) = reportDownloadState(
        state,
        stored = {
            reads++
            stored
        },
        write = { writes++ },
        onDownloaded = { finished += it.videoId },
    )

    @Test
    fun aDownloadThatJustFinishedIsNew() =
        runTest {
            report(DownloadState.STATE_DOWNLOADED, song(DownloadState.STATE_NOT_DOWNLOADED))
            assertEquals(1, writes)
            assertEquals(listOf("a"), finished)
        }

    @Test
    fun aFinishedDownloadReportedAgainIsLeftAlone() =
        runTest {
            repeat(2) { report(DownloadState.STATE_DOWNLOADED, song(DownloadState.STATE_DOWNLOADED)) }
            assertEquals(0, writes)
            assertEquals(emptyList(), finished)
        }

    @Test
    fun aDownloadWithoutADateGetsOne() =
        runTest {
            report(DownloadState.STATE_DOWNLOADED, song(DownloadState.STATE_DOWNLOADED, dated = false))
            assertEquals(1, writes)
            assertEquals(emptyList(), finished)
        }

    @Test
    fun aSongThatIsNotStoredIsOnlyWritten() =
        runTest {
            report(DownloadState.STATE_DOWNLOADED, null)
            assertEquals(1, writes)
            assertEquals(emptyList(), finished)
        }

    @Test
    fun otherStatesAreWrittenWithoutReading() =
        runTest {
            report(DownloadState.STATE_DOWNLOADING, song(DownloadState.STATE_DOWNLOADED))
            report(DownloadState.STATE_NOT_DOWNLOADED, song(DownloadState.STATE_DOWNLOADED))
            assertEquals(0, reads)
            assertEquals(2, writes)
            assertEquals(emptyList(), finished)
        }
}
