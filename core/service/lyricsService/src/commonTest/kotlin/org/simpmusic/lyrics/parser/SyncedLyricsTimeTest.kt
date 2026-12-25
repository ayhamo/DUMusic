/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class SyncedLyricsTimeTest {
    @Test
    fun twoDigitsAreHundredths() {
        val lines = parseSyncedLyrics("[00:27.90]one\n[01:02.05]two").lyrics?.lines.orEmpty()
        assertEquals(listOf("27900", "62050"), lines.map { it.startTimeMs })
    }

    private fun read(text: String) = parseSyncedLyrics(text).lyrics?.lines.orEmpty().map { it.startTimeMs to it.words }

    @Test
    fun otherWaysToWriteATime() {
        val expected = listOf("65200" to "a")
        listOf("[1:05.20]a", "[01:05.200]a", "[01:05,20]a", "[1:5.2]a").forEach { assertEquals(expected, read(it), it) }
        assertEquals(listOf("65000" to "a"), read("[01:05]a"))
    }

    @Test
    fun aLineWithSeveralTimesIsSungAtEach() {
        assertEquals(listOf("10000" to "chorus", "20000" to "verse", "30000" to "chorus"), read("[00:10.00][00:30.00]chorus\n[00:20.00]verse"))
        assertEquals(listOf("10000" to "chorus", "30000" to "chorus"), read("[00:10.00] [00:30.00] chorus"))
    }

    @Test
    fun tagsAndLinesWithoutATimeAreLeftOut() {
        assertEquals(listOf("1000" to "♫", "2000" to "[Chorus] a"), read("[ar:Someone]\n[offset:+250]\nno time\n[00:01.00] \n[00:02.00][Chorus] a\n[00:03.00]"))
    }
}
