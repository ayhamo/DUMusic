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
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** How loud the song is over time, and from that where its music ends, its intro ends and its outro starts. */
internal class Levels(private val rate: Double) {
    private val weighting = Chain.loudness(rate)
    private val loudness = MeanSquares((LOUDNESS_SEC * rate).roundToInt())
    private val power = MeanSquares((POWER_SEC * rate).roundToInt())
    private val quarters = MeanSquares((END_SEC * rate).roundToInt())

    fun push(x: Double) {
        loudness.push(weighting.run(x))
        power.push(x)
        quarters.push(x)
    }

    /** Needs [into]'s beat length and duration: energy is measured over four bars at a time. */
    fun finish(into: ForkV2Analysis) {
        into.loudnessCurve = curve(LOUDNESS_SEC, loudness) { max(-120.0, rounded(10 * log10(it + 1e-30), 10)) }
        into.contentEndSec = musicEnd()
        power.finish()
        sections(into)
    }

    private fun curve(seconds: Double, of: MeanSquares, value: (Double) -> Double): ForkV2Analysis.Curve? {
        if (of.values.size == 0) return null
        return ForkV2Analysis.Curve().apply {
            step = (seconds * rate).roundToInt() / rate
            values = DoubleArray(of.values.size) { value(of.values[it]) }
        }
    }

    private fun sections(a: ForkV2Analysis) {
        val beat = a.beatIntervalSec.takeIf { it > 0 } ?: a.tailGrid?.beatIntervalSec ?: 0.0
        val window = if (beat > 0) beat * 16 else 4.0
        val step = (POWER_SEC * rate).roundToInt() / rate
        val length = max(1, (window / step).roundToInt())
        val levels = power.values.toArray().asList().chunked(length) { sqrt(it.average()) }
        val peak = max(levels.maxOrNull() ?: 0.0, 1e-9)
        val energy = levels.map { it / peak }
        a.energyCurve = energy.toDoubleArray()
        a.energy = if (energy.isEmpty()) 0.0 else energy.average()
        // full energy: two windows in a row at 60% of the loudest
        val full = energy.zipWithNext { x, y -> x >= FULL && y >= FULL }
        val first = full.indexOf(true)
        val last = full.lastIndexOf(true)
        val duration = a.durationSec
        a.introEndSec = min(if (first < 0) 0.0 else first * window, duration / 3)
        a.outroStartSec = max(if (last < 0) duration else min(duration, (last + 2) * window), duration / 2)
    }

    /** Where the music ends: before trailing silence, else after the last second and a half that isn't fading away. */
    private fun musicEnd(): Double {
        val n = quarters.values.size
        if (n < 12) return Double.NaN
        val level = DoubleArray(n) { sqrt(quarters.values[it]) }
        val sorted = level.sortedArray()
        val usual = sorted[(n * 0.85).toInt()]
        val noise = sorted[(n * 0.05).toInt()]
        if (usual <= 0) return Double.NaN
        val music = maxOf(0.0025, min(noise * 2.6, usual * 0.28), usual * 0.1)
        val silence = max(0.0015, min(music * 0.25, usual * 0.04))
        val sounding = level.indexOfLast { it >= silence } + 1
        if ((n - sounding) * END_SEC >= 0.35) return sounding * END_SEC
        for (from in n - 6 downTo 0) {
            val six = level.slice(from until from + 6)
            if (six.count { it >= music } >= 3 && six.average() >= 0.85 * music) return (from + 6) * END_SEC
        }
        return Double.NaN
    }

    private companion object {
        const val LOUDNESS_SEC = 0.1
        const val POWER_SEC = 0.05
        const val END_SEC = 0.25
        const val FULL = 0.6
    }
}
