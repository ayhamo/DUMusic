/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.dsp

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The Effects lane's returns and the shelf's mid band and loop (editor.md §12, §13). */
class ForkMixFxTest {

    private val rate = 8_000

    /** One mono block: [x] sent at these levels, then the returns and a deck's noise added to it. */
    private fun block(
        fx: ForkMixFx, x: FloatArray, echo: Float = 0f, reverb: Float = 0f, delay: Float = 0f, noise: Float = 0f, noiseWas: Float = noise,
    ) {
        fx.begin(x.size, 1, rate)
        for (i in x.indices) fx.send(i, x[i], echo, reverb, delay)
        fx.render(x, x.size, noiseWas, noise, 0f, 0f)
    }

    @Test
    fun theDelayRepeatsEachTimeAtItsFeedback() {
        val fx = ForkMixFx()
        fx.times(0.375, 0.1) // 800 frames
        val x = FloatArray(4_000).also { it[0] = 1f }
        block(fx, x, delay = 1f)
        assertEquals(1f, x[0], 1e-6f) // the dry sound passes
        assertEquals(1f, x[800], 1e-5f)
        assertEquals(0.3f, x[1_600], 1e-5f)
        assertEquals(0.09f, x[2_400], 1e-5f)
        assertEquals(0f, x[1_200], 1e-6f)
    }

    @Test
    fun theEchoRepeatsAtFeedbackThroughItsLowPass() {
        val fx = ForkMixFx()
        fx.times(0.1, 0.25)
        val x = FloatArray(4_000)
        for (i in 0 until 400) x[i] = 0.5f // a 50 ms block of DC: the 3 kHz low-pass passes it whole
        block(fx, x, echo = 1f)
        assertEquals(0.5f, x[1_000], 0.01f)
        assertEquals(0.5f * 0.45f, x[1_800], 0.01f)
        assertEquals(0.5f * 0.45f * 0.45f, x[2_600], 0.01f)
    }

    @Test
    fun theReturnsRingOnAfterTheSendStopsThenLeaveTheBlockAlone() {
        val fx = ForkMixFx()
        fx.times(0.1, 0.1)
        val x = FloatArray(1_024) { (0.5 * sin(2 * PI * 220 * it / rate)).toFloat() }
        block(fx, x, 0.8f, 0.8f, 0.8f)
        var rang = false
        var blocks = 0
        while (blocks < 200) {
            val b = FloatArray(1_024)
            block(fx, b)
            if (b.any { it != 0f }) rang = true
            blocks++
            if (!fx.ringing) break
        }
        assertTrue(rang)
        assertFalse(fx.ringing)
        assertTrue(blocks * 1_024 < 4 * rate, "rang $blocks blocks")
        val quiet = FloatArray(512) { 0.25f }
        val copy = quiet.copyOf()
        block(fx, quiet)
        assertContentEquals(copy, quiet)
    }

    @Test
    fun theReverbSpreadsAnImpulseOverAboutItsLengthAndDecays() {
        val fx = ForkMixFx()
        val total = (rate * 3.0).toInt()
        val out = FloatArray(total)
        out[0] = 1f
        var at = 0
        while (at < total) {
            val n = minOf(1_024, total - at)
            val b = out.copyOfRange(at, at + n)
            block(fx, b, reverb = if (at == 0) 1f else 0f)
            b.copyInto(out, at)
            at += n
        }
        fun energy(from: Double, to: Double): Double {
            var s = 0.0
            for (i in (from * rate).toInt() until (to * rate).toInt()) s += out[i].toDouble() * out[i]
            return s
        }
        val early = energy(0.01, 0.5)
        val late = energy(1.9, 2.3)
        assertTrue(early > 0 && late > 0, "early $early late $late")
        assertTrue(early > late * 100, "early $early late $late") // 60 dB over 2.4 s
        assertTrue(energy(2.6, 3.0) < late / 10)
    }

    /** The hall's impulse and spectra are made once per rate, not at every set-up (audit 2026-11-26 part 1b #1). */
    @Test
    fun theHallIsMadeOncePerRate() {
        val a = ForkMixFx.reverbFor(rate)!!
        val b = ForkMixFx.reverbFor(rate)!!
        assertTrue(a !== b, "each user gets its own running state")
        assertTrue(a.hall === b.hall, "the impulse's spectra are shared")
    }

    @Test
    fun noisePlaysWhileAimedAndStopsAfter() {
        val fx = ForkMixFx()
        val x = FloatArray(2_000)
        block(fx, x, noise = 1f)
        val peak = x.maxOf { abs(it) }
        assertTrue(peak > 0.05f && peak < 0.5f, "peak $peak")
        block(fx, FloatArray(1_000), noise = 0f, noiseWas = 1f)
        val after = FloatArray(1_000)
        block(fx, after)
        assertTrue(after.all { it == 0f })
    }

    // ───────── the shelf's mid band and loop ─────────

    @Test
    fun aFlatMidBandLeavesTheBlockUntouched() {
        val shelf = ForkMixShelf()
        shelf.aimMid(0f)
        val x = FloatArray(4_000) { (0.5 * sin(2 * PI * 1_000 * (it / 2) / 48_000)).toFloat() }
        val copy = x.copyOf()
        shelf.process(x, x.size, 2, 48_000)
        assertContentEquals(copy, x)
    }

    @Test
    fun theMidBandCutsAThousandHertzAndLeavesTheBass() {
        fun level(hz: Double): Float {
            val shelf = ForkMixShelf()
            shelf.aimMid(-12f)
            var peak = 0f
            repeat(20) { blk ->
                val x = FloatArray(4_800) { i -> (0.5 * sin(2 * PI * hz * (blk * 2_400 + i / 2) / 48_000)).toFloat() }
                shelf.process(x, x.size, 2, 48_000)
                if (blk >= 15) peak = maxOf(peak, x.maxOf { abs(it) })
            }
            return peak
        }
        assertEquals(0.5f * 0.251f, level(1_000.0), 0.02f) // −12 dB
        assertEquals(0.5f, level(60.0), 0.03f)
    }

    @Test
    fun theLoopRepeatsTheFirstSecondsItHeard() {
        val shelf = ForkMixShelf()
        shelf.loopStart(0.01) // 80 frames at 8 kHz
        val x = FloatArray(400) { it.toFloat() / 1_000f }
        shelf.process(x, x.size, 1, rate)
        for (i in 0 until 400) assertEquals((i % 80) / 1_000f, x[i], 1e-6f, "at $i")
    }

    /** A loop kept in one format isn't played into another (stereo now): it ends, and the deck plays as it is. */
    @Test
    fun aLoopEndsWhenTheFormatChanges() {
        val shelf = ForkMixShelf()
        shelf.loopStart(0.01)
        shelf.process(FloatArray(400) { 0.1f }, 400, 1, rate)
        val y = FloatArray(400) { 0.3f }
        shelf.process(y, y.size, 2, rate)
        assertTrue(y.all { it == 0.3f })
    }
}
