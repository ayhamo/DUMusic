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
package fork.analysis

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** One second-order filter, a sample at a time. */
internal class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
    private var x1 = 0.0
    private var x2 = 0.0
    private var y1 = 0.0
    private var y2 = 0.0

    fun run(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1
        x1 = x
        y2 = y1
        y1 = y
        return y
    }

    companion object {
        fun lowPass(hz: Double, rate: Double) = butterworth(hz, rate) { (1 - it) to 1.0 }

        fun highPass(hz: Double, rate: Double) = butterworth(hz, rate) { (1 + it) to -1.0 }

        private fun butterworth(hz: Double, rate: Double, top: (Double) -> Pair<Double, Double>): Biquad {
            val c = cos(2 * PI * hz / rate)
            val alpha = sin(2 * PI * hz / rate) / sqrt(2.0)
            val a0 = 1 + alpha
            val (sum, sign) = top(c)
            return Biquad(sum / 2 / a0, sign * sum / a0, sum / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }
    }
}

/** Filters one after another. */
internal class Chain(private vararg val filters: Biquad) {
    fun run(x: Double): Double {
        var y = x
        for (f in filters) y = f.run(y)
        return y
    }

    companion object {
        fun band(low: Double, high: Double, rate: Double) =
            Chain(Biquad.highPass(low, rate), Biquad.highPass(low, rate), Biquad.lowPass(high, rate), Biquad.lowPass(high, rate))

        /** The ear's weighting of ITU-R BS.1770: a shelf for the head, then a high-pass. */
        fun loudness(rate: Double): Chain {
            val k = tan(PI * 1681.974450955533 / rate)
            val q = 0.7071752369554196
            val high = 10.0.pow(3.999843853973347 / 20)
            val band = high.pow(0.4996667741545416)
            val a0 = 1 + k / q + k * k
            val k2 = tan(PI * 38.13547087602444 / rate)
            val q2 = 0.5003270373238773
            val c0 = 1 + k2 / q2 + k2 * k2
            return Chain(
                Biquad(
                    (high + band * k / q + k * k) / a0,
                    2 * (k * k - high) / a0,
                    (high - band * k / q + k * k) / a0,
                    2 * (k * k - 1) / a0,
                    (1 - k / q + k * k) / a0,
                ),
                Biquad(1.0, -2.0, 1.0, 2 * (k2 * k2 - 1) / c0, (1 - k2 / q2 + k2 * k2) / c0),
            )
        }
    }
}

/** A growing list of numbers without a box around each. */
internal class Numbers {
    private var values = DoubleArray(1024)
    var size = 0
        private set

    operator fun plusAssign(value: Double) {
        if (size == values.size) values = values.copyOf(size * 2)
        values[size++] = value
    }

    operator fun get(i: Int) = values[i]

    fun toArray() = values.copyOf(size)
}

/** The mean square of every [length] samples in a row. */
internal class MeanSquares(private val length: Int) {
    val values = Numbers()
    private var sum = 0.0
    private var count = 0

    fun push(x: Double) {
        sum += x * x
        if (++count == length) close()
    }

    /** Keeps the last, shorter stretch too. */
    fun finish() {
        if (count > 0) close()
    }

    private fun close() {
        values += sum / count
        sum = 0.0
        count = 0
    }
}
