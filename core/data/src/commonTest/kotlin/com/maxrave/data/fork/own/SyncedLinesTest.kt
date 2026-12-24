/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.data.model.metadata.Line
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SyncedLinesTest {
    private fun lyrics(sync: String?) = LyricsEntity("a", false, listOf(Line(endTimeMs = "0", startTimeMs = "1500", words = "one"), Line("", "x", null, "no time")), sync)

    @Test
    fun onlySyncedLyricsHaveTimes() {
        assertEquals(listOf(Triple(1500L, 0L, "one")), lyrics("LINE_SYNCED").syncedLines()?.map { Triple(it.startMs, it.endMs, it.words) })
        assertNull(lyrics("UNSYNCED").syncedLines())
        assertNull(lyrics(null).syncedLines())
    }
}
