/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import kotlin.math.hypot
import kotlin.math.log10
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FadeGainsTest {
    @Test
    fun `it begins and ends with one song at its own level`() {
        fadeGains(0f).let { (from, to) -> assertEquals(1.0, from, 1e-6); assertEquals(0.0, to, 1e-6) }
        fadeGains(1f).let { (from, to) -> assertEquals(0.0, from, 1e-6); assertEquals(1.0, to, 1e-6) }
    }

    @Test
    fun `it dips by no more than 1,7 dB and leaves loud songs room`() {
        for (step in 0..100) {
            val (from, to) = fadeGains(step / 100f)
            val dB = 20 * log10(hypot(from, to))
            assertTrue("$dB dB at $step%", dB in -1.7..0.001)
            // two loud songs, whose peaks added up to 1.18 in the middle of a fade without room
            assertTrue("too loud at $step%", (from + to) / 1.4142 * 1.18 < 1)
        }
    }
}
