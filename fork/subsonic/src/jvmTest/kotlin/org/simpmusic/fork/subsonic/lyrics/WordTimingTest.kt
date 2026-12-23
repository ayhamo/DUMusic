/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.lyrics

import org.simpmusic.fork.subsonic.model.LineRow
import org.simpmusic.fork.subsonic.model.LyricsRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WordTimingTest {
    @Test
    fun `UTF-8 bytes become characters`() {
        val offsets = Utf8Offsets("né 순 😀!")
        assertEquals(1..1, offsets.charRange(1, 2), "é is two bytes")
        assertEquals(3..3, offsets.charRange(4, 6), "순 is three")
        assertEquals(5..6, offsets.charRange(8, 11), "😀 is four, and two chars")
        assertNull(offsets.charRange(8, 40))
        assertNull(offsets.charRange(-1, -1))
        assertNull(offsets.charRange(5, 4))
    }

    @Test
    fun `word stamps inside a line`() {
        val voice = assertNotNull(readWordStamps("<00:10.00> Like <00:10.50> the <01:11.250>legend <01:12.00>"))
        assertEquals("Like the legend ", voice.text)
        assertEquals(listOf(10_000L to 10_500L, 10_500L to 71_250L, 71_250L to 72_000L), voice.words.map { it.startMs to it.endMs })
        voice.words.forEach { assertEquals(it.text, voice.text.substring(it.range!!)) }
        assertNull(readWordStamps("I <3 you"))
    }

    @Test
    fun `the offset moves lines and words alike, never before the start`() {
        val row = LyricsRow(synced = true, offset = 500, line = listOf(LineRow(200, value = "<00:00.200>Hey <00:01.00>you")))
        val line = row.toSongLyrics().lines.single()
        assertEquals("Hey you", line.text)
        assertEquals(0, line.startMs)
        assertEquals(listOf(0L, 500L), line.voices.single().words.map { it.startMs })
    }
}
