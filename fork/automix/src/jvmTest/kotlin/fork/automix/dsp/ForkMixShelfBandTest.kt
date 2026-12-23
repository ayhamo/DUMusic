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
package fork.automix.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The bass band on the decks' shelf (editor.md §3 "The bass band", the extension's 9834354 + bb7cefe): the 250 Hz low
 * shelf plus peaks at 309 and 1475 Hz, gains from `bassStages`. The spec's fit: the kill reads -40.7 dB at 85 Hz, -32
 * at 120, -22 at 170, and within 0.6 dB of flat above 800 Hz; 0 dB passes the samples unchanged.
 */
class ForkMixShelfBandTest {
    private val rate = 48_000

    /** The level in dB of a [hz] sine through a shelf set to [db] (the band, or Auto's shelf alone). */
    private fun levelDb(hz: Double, db: Float, band: Boolean): Double {
        val s = ForkMixShelf()
        s.snap(db, 0f, bassBand = band)
        val frames = rate // 1 s, measured over the last half
        val x = FloatArray(frames * 2) { i -> (0.5 * sin(2 * PI * hz * (i / 2) / rate)).toFloat() }
        for (start in 0 until frames step 1024) {
            val n = minOf(1024, frames - start)
            val block = x.copyOfRange(start * 2, (start + n) * 2)
            s.process(block, block.size, 2, rate)
            block.copyInto(x, start * 2)
        }
        var e = 0.0
        for (i in frames until frames * 2) e += x[i] * x[i].toDouble()
        val rms = sqrt(e / frames)
        return 20 * log10(rms / (0.5 / sqrt(2.0)))
    }

    @Test
    fun theKillFollowsSpotifysIsolator() {
        assertEquals(-40.7, levelDb(85.0, -54f, band = true), 2.5)
        assertEquals(-32.0, levelDb(120.0, -54f, band = true), 2.5)
        assertEquals(-22.0, levelDb(170.0, -54f, band = true), 2.5)
        assertTrue(abs(levelDb(2_000.0, -54f, band = true)) < 0.8)
    }

    @Test
    fun theBoostAndFlat() {
        assertEquals(6.0, levelDb(60.0, 6.0206f, band = true), 1.0)
        assertEquals(0.0, levelDb(85.0, 0f, band = true), 0.01)
    }

    @Test
    fun autosShelfAloneStaysAsItWas() {
        // without the band the shelf is clamped at -24 dB, as before
        assertTrue(levelDb(40.0, -54f, band = false) > -25.0)
    }
}
