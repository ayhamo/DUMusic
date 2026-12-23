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
package fork.analysis.apple

import fork.analysis.Fft
import fork.analysis.Numbers
import fork.analysis.hann
import kotlin.math.hypot
import kotlin.math.ln1p
import kotlin.math.max
import kotlin.math.roundToInt

/** Where our copy's sound rises: a value every 10 ms, 1 on average. Apple's beats are checked against it. */
class OnsetEnvelope(private val rate: Int) {
    private val size = generateSequence(1) { it * 2 }.first { it >= 0.046 * rate }
    private val hop = (STEP_SEC * rate).roundToInt()
    private val fft = Fft(size)
    private val window = hann(size)
    private val recent = FloatArray(size)
    private var count = 0L
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)
    private var before = DoubleArray(size / 2 + 1)
    private var now = DoubleArray(size / 2 + 1)
    private val rises = Numbers()

    fun push(x: Float) {
        recent[(count++ % size).toInt()] = x
        if (count < size || (count - size) % hop != 0L) return
        for (i in 0 until size) {
            re[i] = recent[((count + i) % size).toInt()] * window[i]
            im[i] = 0.0
        }
        fft.run(re, im)
        var rise = 0.0
        for (k in now.indices) {
            now[k] = ln1p(1000 * hypot(re[k], im[k]))
            rise += max(0.0, now[k] - before[k])
        }
        rises += if (rises.size == 0) 0.0 else rise
        before = now.also { now = before }
    }

    /** The rises above their half-second average. */
    fun finish(): Curve {
        val n = rises.size
        val values = DoubleArray(n)
        var around = 0.0
        for (i in 0 until minOf(n, HALF_MEAN)) around += rises[i]
        for (i in 0 until n) {
            if (i + HALF_MEAN < n) around += rises[i + HALF_MEAN]
            if (i - HALF_MEAN - 1 >= 0) around -= rises[i - HALF_MEAN - 1]
            values[i] = max(0.0, rises[i] - around / (2 * HALF_MEAN))
        }
        val mean = values.average().takeIf { it > 0 } ?: 1.0
        for (i in values.indices) values[i] /= mean
        return Curve((size - hop) / 2.0 / rate + LATE_SEC, hop.toDouble() / rate, values)
    }

    class Curve(private val start: Double, private val step: Double, private val values: DoubleArray) {
        val end: Double get() = start + values.size * step

        /** The mean height at [beats] moved by [shift], each the highest of the three values around it; NaN under 8 beats. */
        fun at(beats: DoubleArray, shift: Double): Double {
            var sum = 0.0
            var count = 0
            for (b in beats) {
                val i = halfUp((b + shift - start) / step)
                if (i < 1 || i >= values.size - 1) continue
                sum += maxOf(values[i - 1], values[i], values[i + 1])
                count++
            }
            return if (count >= 8) sum / count else Double.NaN
        }
    }

    private companion object {
        const val STEP_SEC = 0.01
        const val HALF_MEAN = 25

        /** The rise comes this long before a beat as Apple places it (measured on 315 songs, apple-analysis.md). */
        const val LATE_SEC = 0.011
    }
}

internal fun halfUp(x: Double): Int = kotlin.math.floor(x + 0.5).toInt()
