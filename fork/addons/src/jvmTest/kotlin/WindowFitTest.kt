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
package org.simpmusic.fork.addons

import org.simpmusic.fork.addons.fit.Resample
import org.simpmusic.fork.addons.fit.WindowFit
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowFitTest {
    private val rate = WindowFit.RATE

    /** The rulebook's made-up song: a kick and a hat on every beat, a chord on every fourth. */
    private fun song(seed: Int, seconds: Int = 120): FloatArray {
        val random = Mulberry(seed)
        val x = DoubleArray(seconds * rate)
        var beat = 0
        while (beat * 0.5 < seconds) {
            val at = (beat * 0.5 * rate).toInt()
            val kick = 0.3 + 0.7 * random.next()
            val hat = 0.1 * random.next()
            for (i in 0 until minOf(rate / 2, x.size - at)) {
                val t = i / rate.toDouble()
                x[at + i] += kick * exp(-8 * t) * sin(2 * PI * 60 * t)
                if (t >= 0.25) x[at + i] += hat * exp(-30 * (t - 0.25)) * (2 * random.next() - 1)
            }
            if (beat % 4 == 0) {
                repeat(3) {
                    val f = 110 + 770 * random.next()
                    val g = 0.05 + 0.1 * random.next()
                    for (i in 0 until minOf(2 * rate, x.size - at)) x[at + i] += g * sin(2 * PI * f * i / rate)
                }
            }
            beat++
        }
        val scale = 10.0.pow(-12 / 20.0) / x.maxOf { abs(it) }
        return FloatArray(x.size) { (x[it] * scale).toFloat() }
    }

    private class Mulberry(private var a: Int) {
        fun next(): Double {
            a += 0x6D2B79F5
            var t = (a xor (a ushr 15)) * (1 or a)
            t = (t + (t xor (t ushr 7)) * (61 or t)) xor t
            return ((t xor (t ushr 14)).toLong() and 0xFFFFFFFFL) / 4294967296.0
        }
    }

    private val youtube = song(1)

    private fun part(x: FloatArray, fromSec: Double, seconds: Double) =
        Resample.to(x, rate.toDouble(), rate.toDouble(), rate / 2.0, fromSec * rate, (seconds * rate).toInt())

    private fun check(copyIs: FloatArray, shiftSec: Double, atSec: Double, gain: Float = 1f): WindowFit.Match? {
        val copy = part(copyIs, atSec - shiftSec, WindowFit.WINDOW_SEC)
        for (i in copy.indices) copy[i] *= gain
        val (from, length) = WindowFit.youtubePart(atSec)
        return WindowFit.match(part(youtube, from, length), from, copy, atSec)
    }

    @Test
    fun `a shifted copy is found to the millisecond`() {
        for (shift in listOf(0.0, 0.7, -2.3, -0.1172, 11.0, -9.0)) {
            for (at in listOf(15.0, 75.0)) {
                val match = assertNotNull(check(youtube, shift, at), "$shift s at $at s")
                assertEquals(shift, match.offsetSec, 0.001, "$shift s at $at s")
                assertEquals(0.0, match.gainDb, 0.1)
            }
        }
    }

    @Test
    fun `another song on the same beat is refused`() {
        val other = song(2)
        for (at in listOf(15.0, 75.0)) assertNull(check(other, 0.0, at))
    }

    @Test
    fun `a window at the very start works`() {
        assertEquals(0.0, assertNotNull(check(youtube, 0.0, 0.0)).offsetSec, 0.001)
    }

    @Test
    fun `the level follows YouTube's, and is raised by 6 dB at most`() {
        assertEquals(-6.0, assertNotNull(check(youtube, 0.0, 30.0, gain = 2f)).gainDb, 0.1)
        assertEquals(3.0, assertNotNull(check(youtube, 0.7, 30.0, gain = 0.7079f)).gainDb, 0.1)
        assertEquals(6.0, assertNotNull(check(youtube, 0.0, 30.0, gain = 0.3f)).gainDb, 0.001)
    }

    @Test
    fun `silence and too little sound match nothing`() {
        val (from, length) = WindowFit.youtubePart(30.0)
        val theirs = part(youtube, from, length)
        assertNull(WindowFit.match(theirs, from, FloatArray((WindowFit.WINDOW_SEC * rate).toInt()), 30.0))
        assertNull(WindowFit.match(theirs, from, FloatArray(rate), 30.0))
        assertNull(WindowFit.match(FloatArray(0), from, part(youtube, 30.0, 12.0), 30.0))
    }

    @Test
    fun `another sample rate is brought to the check's own`() {
        val tone = FloatArray(48_000) { sin(2 * PI * 440 * it / 48_000).toFloat() }
        val out = Resample.forFit(tone, 48_000)
        assertEquals(rate, out.size)
        val worst = (1000 until 21_000).fold(0.0) { top, i -> max(top, abs(out[i] - sin(2 * PI * 440 * i / rate))) }
        assertTrue(worst < 0.01, "off by $worst")
    }
}
