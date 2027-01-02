/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay

import org.simpmusic.fork.addonplay.play.Leveler
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LevelerTest {
    private val rate = 48_000

    private fun tone(
        hz: Int,
        level: Float,
        seconds: Int = 3,
    ) = FloatArray(rate * seconds) { (level * sin(2 * PI * hz * it / rate)).toFloat() }

    /** Overtones 2 to 11 against the tone itself, in the last second. */
    private fun distortion(
        sound: FloatArray,
        hz: Int,
    ): Double {
        fun part(of: Int): Double {
            var re = 0.0
            var im = 0.0
            for (i in 0 until rate) {
                val at = 2 * PI * hz * of * i / rate
                re += sound[sound.size - rate + i] * cos(at)
                im += sound[sound.size - rate + i] * sin(at)
            }
            return hypot(re, im)
        }
        return sqrt((2..11).sumOf { part(it) * part(it) }) / part(1)
    }

    @Test
    fun `a deep tone raised past the ceiling keeps its shape`() {
        for (hz in listOf(40, 60, 100)) {
            val sound = tone(hz, 0.98f)
            Leveler(2f, rate, 1).apply(sound, sound.size)
            assertTrue(distortion(sound, hz) < 0.0005, "$hz Hz: ${distortion(sound, hz)}")
        }
    }

    @Test
    fun `nothing passes the ceiling and every channel is turned down alike`() {
        val random = kotlin.random.Random(1)
        val sound = FloatArray(rate * 2) { (random.nextFloat() * 2 - 1) * if (it / 9_000 % 2 == 0) 1f else 0.2f }
        val before = sound.copyOf()
        Leveler(4f, rate, 2).apply(sound, sound.size)
        assertTrue(sound.all { abs(it) <= 0.98001f })
        for (i in sound.indices step 2) assertEquals(sound[i] * before[i + 1], sound[i + 1] * before[i], 1e-5f)
    }

    @Test
    fun `the gain waits 30 ms after a peak and then comes back`() {
        val sound = FloatArray(rate) { 0.1f }
        sound[100] = 0.98f
        Leveler(2f, rate, 1).apply(sound, sound.size)
        assertEquals(0.2f, sound[99], 1e-5f)
        assertEquals(0.98f, sound[100], 1e-5f)
        assertEquals(0.1f, sound[100 + 1_440], 1e-5f)
        assertTrue(sound[100 + 1_442] > 0.1f)
        assertEquals(0.2f, sound.last(), 1e-4f)
    }

    @Test
    fun `a cut goes straight through`() {
        val sound = floatArrayOf(1f, -0.5f)
        Leveler(0.5f, rate, 1).apply(sound, 2)
        assertEquals(listOf(0.5f, -0.25f), sound.toList())
    }
}
