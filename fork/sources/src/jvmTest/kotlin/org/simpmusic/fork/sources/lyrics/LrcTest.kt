/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.lyrics

import org.simpmusic.fork.sources.model.LyricsLine
import org.simpmusic.fork.sources.model.LyricsWord
import org.simpmusic.fork.sources.tags.decodeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LrcTest {
    @Test
    fun `lines with times, without the header`() {
        val lyrics = assertNotNull(parseLyrics("[ar:Someone]\n[la:en]\n[00:12.5]one\n[01:02.03] two\n[01:05.004]\n"))
        assertTrue(lyrics.synced)
        assertEquals("en", lyrics.language)
        assertEquals(listOf(12_500L, 62_030L, 65_004L), lyrics.lines.map { it.startMs })
        assertEquals(LyricsLine(12_500, "one", 62_030), lyrics.lines.first())
    }

    @Test
    fun `a line sung twice comes twice, in order`() {
        assertEquals(listOf("a", "b", "a"), parseLyrics("[00:01.00][00:03.00]a\n[00:02.00]b")!!.lines.map { it.text })
    }

    @Test
    fun `word times`() {
        val lyrics = parseLyrics("[00:01.00]v1: <00:01.00>Hel<00:01.50>lo <00:02.00>you\n[00:04.00]x")!!
        assertTrue(lyrics.wordTimed)
        assertEquals("Hello you", lyrics.lines.first().text)
        assertEquals(
            listOf(LyricsWord(1_000, 1_500, "Hel"), LyricsWord(1_500, 2_000, "lo "), LyricsWord(2_000, 4_000, "you")),
            lyrics.lines.first().words,
        )
    }

    @Test
    fun `an offset moves everything earlier`() {
        val lyrics = parseLyrics("[offset:500]\n[00:01.00]<00:01.00>a<00:02.00>")!!
        assertEquals(500, lyrics.lines.single().startMs)
        assertEquals(LyricsWord(500, 1_500, "a"), lyrics.lines.single().words.single())
    }

    @Test
    fun `plain words are lyrics too, a header alone isn't`() {
        val plain = parseLyrics("one\n[Chorus]\ntwo")!!
        assertFalse(plain.synced)
        assertEquals(listOf("one", "[Chorus]", "two"), plain.lines.map { it.text })
        assertNull(parseLyrics("[ar:Someone]\n[00:01.00]\n"))
        assertNull(parseLyrics(" \n"))
    }

    @Test
    fun `any encoding`() {
        for (bytes in listOf("Größe".encodeToByteArray(), "\uFEFFGröße".encodeToByteArray(), "Größe".toByteArray(Charsets.UTF_16), "Größe".toByteArray(charset("windows-1252")))) {
            assertEquals("Größe", decodeText(bytes))
        }
    }

    @Test
    fun `words before the first word time stay`() {
        val lines = parseLyrics("[00:01.00]Hello <00:01.50>world\n[00:03.00]Bye<00:04.00>")!!.lines
        assertEquals(listOf("Hello world", "Bye"), lines.map { it.text })
        assertEquals(listOf(LyricsWord(1_000, 1_500, "Hello "), LyricsWord(1_500, 3_000, "world")), lines.first().words)
        assertEquals(listOf(LyricsWord(3_000, 4_000, "Bye")), lines.last().words)
    }
}
