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
