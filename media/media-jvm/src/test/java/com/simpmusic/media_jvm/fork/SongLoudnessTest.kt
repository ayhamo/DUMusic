/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.log10
import kotlin.math.pow

class SongLoudnessTest {
    @Test
    fun `mpv's cubed volume ends up at the wanted decibels`() {
        for (gainDb in listOf(0f, -3f, -7.5f, -15f)) {
            val amplitude = mpvVolumeFactor(gainDb).pow(3)
            assertEquals(gainDb.toDouble(), 20 * log10(amplitude), 1e-6)
        }
    }
}
