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

import fork.automix.plan.ForkV2Analysis
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The song's bass: how it moves over time, and how much of it is sub-bass. */
internal class LowEnd(rate: Double) {
    private val step = max(1, (rate / 2756.25).roundToInt())
    private val lowRate = rate / step
    private val before = Chain(Biquad.lowPass(400.0, rate), Biquad.lowPass(400.0, rate))
    private var low = FloatArray(1 shl 16) // everything under 400 Hz, at about 2.8 kHz
    private var size = 0
    private var skip = 0

    fun push(x: Double) {
        val y = before.run(x)
        if (skip == 0) {
            if (size == low.size) low = low.copyOf(size * 2)
            low[size++] = y.toFloat()
            skip = step
        }
        skip--
    }

    fun finish(into: ForkV2Analysis) {
        into.subBassRatio = subBassRatio()
        into.bassCurve = curve()
    }

    /** log10 of the energy at 25-60 Hz over 60-250 Hz in the song's middle three fifths. */
    private fun subBassRatio(): Double {
        val sub = Chain.band(25.0, 60.0, lowRate)
        val bass = Chain.band(60.0, 250.0, lowRate)
        var subEnergy = 0.0
        var bassEnergy = 0.0
        for (i in size / 5 until size.toLong().times(4).div(5).toInt()) {
            subEnergy += sub.run(low[i].toDouble()).let { it * it }
            bassEnergy += bass.run(low[i].toDouble()).let { it * it }
        }
        return if (subEnergy > 0 && bassEnergy > 0) log10(subEnergy / bassEnergy) else Double.NaN
    }

    /** 35-140 Hz every quarter second; 1 is the song's usual level, the upper quarter of its seconds. */
    private fun curve(): ForkV2Analysis.Curve? {
        val band = Chain.band(35.0, 140.0, lowRate)
        val levels = ArrayList<Double>()
        var at = 0
        while (true) {
            val end = ((levels.size + 1) * STEP_SEC * lowRate).roundToInt()
            if (end > size) break
            var sum = 0.0
            val count = end - at
            while (at < end) sum += band.run(low[at++].toDouble()).let { it * it }
            levels += sqrt(sum / count)
        }
        if (levels.isEmpty()) return null
        val seconds = levels.chunked((1 / STEP_SEC).toInt()) { it.average() }.sorted()
        val usual = max(seconds[((seconds.size - 1) * 0.75).roundToInt()], 1e-6)
        return ForkV2Analysis.Curve().apply {
            step = STEP_SEC
            values = DoubleArray(levels.size) { rounded(levels[it] / usual, 1000) }
        }
    }

    private companion object {
        const val STEP_SEC = 0.25
    }
}

internal fun rounded(x: Double, parts: Int) = kotlin.math.round(x * parts) / parts
