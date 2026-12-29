/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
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
        if (fromRate < 1 || toRate < 1 || fromRate % 1.0 != 0.0 || toRate % 1.0 != 0.0) return direct(x, fromRate, toRate, cutoffHz, start, count)
        // Whole rates: every [period]th sample lies [advance] further on, between the same two samples, and has the same weights.
        val shared = gcd(fromRate.toLong(), toRate.toLong())
        val advance = fromRate.toLong() / shared
        val periodLong = toRate.toLong() / shared
        if (periodLong > count / 4) return direct(x, fromRate, toRate, cutoffHz, start, count)
        val period = periodLong.toInt()

        val cutoff = min(cutoffHz, 0.5 * min(fromRate, toRate))
        val reach = ceil(4 * fromRate / cutoff)
        val g = 2 * cutoff / fromRate
        val step = fromRate / toRate
        val first = IntArray(period)
        val weights = Array(period) { r ->
            val t = (start + r) * step
            first[r] = ceil(t - reach).toInt()
            DoubleArray(floor(t + reach).toInt() - first[r] + 1) { j ->
                val u = t - (first[r] + j)
                val angle = PI * g * u
                val sinc = if (u == 0.0) 1.0 else sin(angle) / angle
                g * sinc * (0.5 + 0.5 * cos(PI * u / reach))
            }
        }
        return FloatArray(count) { n ->
            val w = weights[n % period]
            val base = first[n % period] + n / period * advance
            var sum = 0.0
            for (j in max(0L, -base).toInt() until min(w.size.toLong(), x.size - base).toInt()) sum += x[(base + j).toInt()] * w[j]
            sum.toFloat()
        }
    }

    /** The same with every weight worked out anew, for rates whose weights hardly come back. */
    internal fun direct(x: FloatArray, fromRate: Double, toRate: Double, cutoffHz: Double, start: Double, count: Int): FloatArray {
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

    private tailrec fun gcd(a: Long, b: Long): Long = if (b == 0L) a else gcd(b, a % b)

    /** Any sound at [WindowFit.RATE]. */
    fun forFit(mono: FloatArray, rate: Int): FloatArray =
        if (rate == WindowFit.RATE) {
            mono
        } else {
            to(mono, rate.toDouble(), WindowFit.RATE.toDouble(), WindowFit.RATE / 2.0, 0.0, (mono.size.toLong() * WindowFit.RATE / rate).toInt())
        }
}
