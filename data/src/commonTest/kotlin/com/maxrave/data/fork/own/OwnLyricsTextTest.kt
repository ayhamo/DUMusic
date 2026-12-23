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

import com.maxrave.domain.fork.OwnLyrics
import com.maxrave.domain.fork.OwnLyricsLine
import kotlin.test.Test
import kotlin.test.assertEquals

class OwnLyricsTextTest {
    @Test
    fun `word times come as SimpMusic writes them`() {
        val lyrics =
            OwnLyrics(
                listOf(
                    OwnLyricsLine(1_000, null, "Hello world", listOf(1_000L to "Hel", 1_200L to "lo ", 1_500L to "world")),
                    OwnLyricsLine(3_000, 4_000, "all at once"),
                    OwnLyricsLine(5_000, null, ""),
                ),
                synced = true,
            ).toLyrics()
        assertEquals("RICH_SYNCED", lyrics.syncType)
        assertEquals(listOf("<00:01.00>Hello <00:01.50>world", "<00:03.00>all at once", "♫"), lyrics.lines?.map { it.words })
        assertEquals(listOf("3000", "4000", "0"), lyrics.lines?.map { it.endTimeMs })
    }

    @Test
    fun `lines with and without times`() {
        val lines = listOf(OwnLyricsLine(1_000, null, "one"), OwnLyricsLine(2_000, null, ""))
        val synced = OwnLyrics(lines, synced = true).toLyrics()
        assertEquals("LINE_SYNCED" to listOf("one", "♫"), synced.syncType to synced.lines?.map { it.words })
        val plain = OwnLyrics(listOf(OwnLyricsLine(null, null, "one"), OwnLyricsLine(null, null, "")), synced = false).toLyrics()
        assertEquals("UNSYNCED" to listOf("one", ""), plain.syncType to plain.lines?.map { it.words })
    }
}
