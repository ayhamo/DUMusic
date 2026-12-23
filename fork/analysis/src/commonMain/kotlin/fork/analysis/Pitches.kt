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
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Which of the twelve notes sound, twice a second and over the whole song. */
internal class Pitches(private val rate: Double) {
    private val size = 1 shl ceil(log2(max(512.0, rate / 2.7))).toInt()
    private val hop = max(1, (STEP_SEC * rate).roundToInt())
    private val fft = Fft(size)
    private val window = DoubleArray(size) { 0.5 - 0.5 * cos(2 * PI * it / (size - 1)) }
    private val recent = FloatArray(size)
    private var count = 0L
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)
    private val lowest = max(2, ceil(65 * size / rate).toInt())
    private val highest = min(size / 2 - 2, floor(min(2100.0, rate * 0.45) * size / rate).toInt())
    private val magnitude = DoubleArray(highest + 2)
    private val sorted = DoubleArray(highest - lowest + 1)
    private val frames = ArrayList<DoubleArray>()

    fun push(x: Float) {
        recent[(count++ % size).toInt()] = x
        if (count >= size && (count - size) % hop == 0L) frames += measure()
    }

    private fun measure(): DoubleArray {
        for (i in 0 until size) {
            re[i] = recent[((count + i) % size).toInt()] * window[i]
            im[i] = 0.0
        }
        fft.run(re, im)
        for (k in lowest - 1..highest + 1) magnitude[k] = hypot(re[k], im[k])
        magnitude.copyInto(sorted, 0, lowest, highest + 1)
        sorted.sort()
        val floor = sorted[sorted.size / 2] * 2
        val notes = DoubleArray(12)
        for (k in lowest..highest) {
            val here = magnitude[k]
            if (here <= floor || here <= magnitude[k - 1] || here < magnitude[k + 1]) continue
            val left = ln(magnitude[k - 1] + 1e-12)
            val right = ln(magnitude[k + 1] + 1e-12)
            val bend = left - 2 * ln(here + 1e-12) + right
            val shift = if (bend < 0) ((left - right) / 2 / bend).coerceIn(-0.5, 0.5) else 0.0
            val pitch = 69 + 12 * log2((k + shift) * rate / size / 440)
            val below = floor(pitch).toInt()
            val near = cos((pitch - below) * PI / 2).pow(2)
            notes[below.mod(12)] += sqrt(here) * near
            notes[(below + 1).mod(12)] += sqrt(here) * (1 - near)
        }
        return notes
    }

    fun finish(into: ForkV2Analysis) {
        val totals = frames.map { it.sum() }
        val all = totals.sum()
        if (all <= 0) return
        val usual = max(totals.sorted()[totals.size / 2], 1e-9)
        into.chroma = DoubleArray(12) { n -> rounded(frames.sumOf { it[n] } / all, 10_000) }
        into.chromaCurve =
            ForkV2Analysis.ChromaCurve().apply {
                start = rounded(size / 2 / rate, 1000)
                step = hop / rate
                values = Array(frames.size) { f -> DoubleArray(12) { rounded(frames[f][it] / max(totals[f], 1e-12), 1000) } }
                weights = DoubleArray(frames.size) { rounded(min(totals[it] / usual, 4.0), 1000) }
            }
    }

    private companion object {
        const val STEP_SEC = 0.5
    }
}
