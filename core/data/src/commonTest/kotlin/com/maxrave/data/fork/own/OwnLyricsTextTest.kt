/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import com.maxrave.domain.data.model.metadata.LineSide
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
    fun `two singers stand on two sides`() {
        val duet = listOf(OwnLyricsLine(1_000, null, "one", singer = "v1"), OwnLyricsLine(2_000, null, "two", singer = "v2"), OwnLyricsLine(3_000, null, "three"))
        assertEquals(listOf(LineSide.LEFT, LineSide.RIGHT, null), OwnLyrics(duet, synced = true).toLyrics().lines?.map { it.side })
        assertEquals(listOf(null, null), OwnLyrics(duet.drop(1), synced = true).toLyrics().lines?.map { it.side })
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
