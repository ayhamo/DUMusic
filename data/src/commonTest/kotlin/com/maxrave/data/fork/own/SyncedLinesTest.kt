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
