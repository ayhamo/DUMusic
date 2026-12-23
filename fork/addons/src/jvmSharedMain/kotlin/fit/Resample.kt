/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.fit

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Band-limited resampling with a Hann-windowed sinc. */
object Resample {
    /**
     * [count] samples at [toRate], the first at [start] (counted in the new rate; it may be fractional or
     * before the sound, which is silent there).
     */
    fun to(x: FloatArray, fromRate: Double, toRate: Double, cutoffHz: Double, start: Double, count: Int): FloatArray {
        val cutoff = min(cutoffHz, 0.5 * min(fromRate, toRate))
        val reach = ceil(4 * fromRate / cutoff)
        val g = 2 * cutoff / fromRate
        val step = fromRate / toRate
        return FloatArray(max(0, count)) { n ->
            val t = (start + n) * step
            var sum = 0.0
            for (k in max(0.0, ceil(t - reach)).toInt()..min(x.size - 1.0, floor(t + reach)).toInt()) {
                val u = t - k
                val angle = PI * g * u
                val sinc = if (u == 0.0) 1.0 else sin(angle) / angle
                sum += x[k] * g * sinc * (0.5 + 0.5 * cos(PI * u / reach))
            }
            sum.toFloat()
        }
    }

    /** Any sound at [WindowFit.RATE]. */
    fun forFit(mono: FloatArray, rate: Int): FloatArray =
        if (rate == WindowFit.RATE) {
            mono
        } else {
            to(mono, rate.toDouble(), WindowFit.RATE.toDouble(), WindowFit.RATE / 2.0, 0.0, (mono.size.toLong() * WindowFit.RATE / rate).toInt())
        }
}
