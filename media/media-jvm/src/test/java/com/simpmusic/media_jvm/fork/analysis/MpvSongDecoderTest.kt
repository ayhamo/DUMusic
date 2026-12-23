/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.analysis

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvSongDecoderTest {
    @Test
    fun aStreamThatBrokeOffIsNotAWholeSong() {
        val stream = "https://example.com/song"
        assertFalse(MpvSongDecoder.isWhole(stream, 97.0, 215.3))
        assertTrue(MpvSongDecoder.isWhole(stream, 215.2, 215.3))
        assertTrue("a length nobody told", MpvSongDecoder.isWhole(stream, 97.0, null))
        assertTrue("a file is all there", MpvSongDecoder.isWhole("C:\\Music\\song.mp3", 97.0, 215.3))
    }
}
