/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import org.simpmusic.lyrics.FoundLyrics
import org.simpmusic.lyrics.domain.Lyrics
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LyricsIsrcTest {
    private fun found(
        title: String,
        seconds: Int?,
    ) = FoundLyrics(title, "Taylor Swift", seconds, Lyrics(), "USCJY0803275")

    @Test
    fun theSameSongGivesItsCode() {
        assertEquals("USCJY0803275", found("You Belong With Me", 232).isrcOf("You Belong With Me (Official Video)", 231))
    }

    @Test
    fun aNewRecordingWithTheSameWordsDoesNot() {
        assertNull(found("You Belong With Me (Taylor's Version)", 231).isrcOf("You Belong With Me", 231))
    }

    @Test
    fun anUnknownOrOtherLengthDoesNot() {
        assertNull(found("You Belong With Me", null).isrcOf("You Belong With Me", 231))
        assertNull(found("You Belong With Me", 231).isrcOf("You Belong With Me", 0))
        assertNull(found("You Belong With Me", 236).isrcOf("You Belong With Me", 231))
    }
}
