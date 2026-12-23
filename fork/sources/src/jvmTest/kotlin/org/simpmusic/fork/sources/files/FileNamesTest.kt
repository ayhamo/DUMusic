/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.files

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FileNamesTest {
    @Test
    fun `what a name says`() {
        assertEquals(NameGuess("Title", "Artist", 3), guessFromName("a/03 - Artist - Title.mp3"))
        assertEquals(NameGuess("Title", null, 7), guessFromName("07. Title.flac"))
        assertEquals(NameGuess("99 Luftballons", "Nena", null), guessFromName("Nena - 99 Luftballons.mp3"))
        assertEquals(NameGuess("99 Luftballons", null, null), guessFromName("99_Luftballons.mp3"))
        assertEquals(NameGuess("1-800", null, null), guessFromName("1-800.mp3"))
    }

    @Test
    fun `the album's picture`() {
        assertEquals("a/Folder.JPG", coverAmong(listOf("a/back.jpg", "a/Folder.JPG", "a/album.png")))
        assertEquals("a/1.png", coverAmong(listOf("a/2.png", "a/1.png", "a/x.txt")))
        assertNull(coverAmong(listOf("a/x.mp3")))
    }

    @Test
    fun `discs and junk`() {
        assertEquals(2, discOfFolder("Album/CD2"))
        assertEquals(1, discOfFolder("Album/Disc 1 - Live"))
        assertNull(discOfFolder("Album/Discovery"))
        assertEquals("Album", albumFolder("Album/cd 1/a.mp3"))
        assertTrue(isJunk("a/._song.mp3") && isJunk("@eaDir") && !isJunk("a/song.mp3"))
    }
}
