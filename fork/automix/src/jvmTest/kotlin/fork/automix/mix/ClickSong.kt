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
package fork.automix.mix

import fork.automix.plan.ForkV2Analysis
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A made-up song with a click on every beat on one side only (3 kHz on a bar's first, else 2 kHz) over pads, kicks,
 * bass and hats on both: the songs of the phone test, so the offline numbers and a recording's compare.
 */
class ClickSong(val bpm: Double, val rate: Int, private val side: Int, private val offset: Double, private val bars: Int = 72) {
    val beat = 60 / bpm
    val seconds = offset + bars * 4 * beat + 1
    val stereo: FloatArray by lazy(::make)
    val frames get() = stereo.size / 2

    fun beatAt(k: Int) = offset + k * beat

    private fun full(bar: Int) = !(bar < 16 || bar in 40 until 48 || bar >= 64)

    private fun make(): FloatArray {
        val n = (seconds * rate).toInt()
        val x = FloatArray(n * 2)
        fun add(at: Double, len: Double, l: Double, r: Double, wave: (Double) -> Double) {
            val from = Math.round(at * rate).toInt()
            for (i in 0 until min((len * rate).toInt(), n - from)) {
                val v = wave(i.toDouble() / rate)
                x[2 * (from + i)] += (v * l).toFloat()
                x[2 * (from + i) + 1] += (v * r).toFloat()
            }
        }
        val noise = Random(1)
        for (bar in 0 until bars) for (q in 0..3) {
            val at = beatAt(bar * 4 + q)
            val hz = if (q == 0) 3000.0 else 2000.0
            add(at, 0.012, if (side == 0) 0.5 else 0.0, if (side == 1) 0.5 else 0.0) { sin(2 * PI * hz * it) * exp(-it / 0.002) }
            val chord = if (bar % 4 < 2) listOf(1.0, 1.189, 1.498) else listOf(0.891, 1.06, 1.335)
            val pad = beat * 0.9
            val level = if (full(bar)) 0.05 else 0.03
            add(at, pad, 0.7, 0.7) { t -> chord.sumOf { sin(2 * PI * ROOT * 4 * it * t) } * min(1.0, t / 0.02) * max(0.0, min(1.0, (pad - t) / 0.02)) * level }
            if (!full(bar)) continue
            add(at, 0.18, 0.7, 0.7) { sin(2 * PI * (50 * it + 1.8 * (1 - exp(-it / 0.03)))) * exp(-it / 0.06) * 0.55 }
            add(at + beat / 2, 0.03, 0.6, 0.6) { noise.nextGaussian() * exp(-it / 0.006) * 0.08 }
            // faded out: cut off, it is a click of its own just before the next beat
            val bass = beat * 0.4
            add(at + beat / 2, bass, 0.7, 0.7) { sin(2 * PI * ROOT * chord[0] * it) * 0.25 * min(1.0, (bass - it) / 0.01) }
        }
        val peak = x.maxOf { abs(it) }
        for (i in x.indices) x[i] *= 0.5f / max(0.5f, peak)
        return x
    }

    /** What the PC's analyser writes for such a song (make.py's json). */
    fun analysis(id: String): ForkV2Analysis {
        val beats = (0 until bars * 4).map(::beatAt)
        val tailFrom = seconds - 60
        fun grid(of: List<Double>) = mapOf("beats" to of, "downbeats" to of.filter { Math.round((it - offset) / beat) % 4 == 0L })
        return ForkV2Analysis.fromJson(
            mapOf(
                "side" to "pc", "videoId" to id, "durationSec" to seconds, "bpm" to bpm, "beatIntervalSec" to beat,
                "firstDownbeatSec" to offset, "gridConfidence" to 1.0, "camelot" to mapOf("num" to 5.0, "letter" to "A"),
                "keyName" to "C minor", "keyConfidence" to 0.9, "energy" to 0.6,
                "energyCurve" to List(12) { if (full(it * bars / 12)) 0.9 else 0.35 },
                "introEndSec" to beatAt(64), "outroStartSec" to beatAt(256),
                "tailGrid" to mapOf(
                    "bpm" to bpm, "beatIntervalSec" to beat, "gridConfidence" to 1.0,
                    "firstDownbeatSec" to beats.filterIndexed { k, _ -> k % 4 == 0 }.first { it >= tailFrom },
                ),
                "headBeats" to grid(beats.filter { it < 60 }), "tailBeats" to grid(beats.filter { it > tailFrom }),
            ),
        )
    }

    private companion object {
        const val ROOT = 65.4
    }
}

/** Seconds where the click nearest [around] starts in channel [side] of [x]: the 1.7-3.4 kHz envelope at 30% of its peak. */
fun clickAt(x: FloatArray, side: Int, rate: Int, around: Double, reach: Double = 0.06): Double? {
    val from = ((around - reach - 0.02) * rate).toInt().coerceAtLeast(0)
    val to = min(x.size / 2, ((around + reach) * rate).toInt())
    if (to <= from) return null
    // a band-pass (RBJ) at 2.4 kHz, the same delay on both sides
    val w = 2 * PI * 2400 / rate
    val alpha = sin(w) / (2 * 1.4)
    val a0 = 1 + alpha
    val b0 = alpha / a0
    val a1 = -2 * kotlin.math.cos(w) / a0
    val a2 = (1 - alpha) / a0
    var x1 = 0.0; var x2 = 0.0; var y1 = 0.0; var y2 = 0.0
    val hold = exp(-1.0 / (0.0005 * rate))
    val env = DoubleArray(to - from)
    var e = 0.0
    for (i in env.indices) {
        val v = x[2 * (from + i) + side].toDouble()
        val y = b0 * (v - x2) - a1 * y1 - a2 * y2
        x2 = x1; x1 = v; y2 = y1; y1 = y
        e = max(abs(y), e * hold)
        env[i] = e
    }
    val first = (0.02 * rate).toInt().coerceAtMost(env.size - 1)
    val peakAt = (first until env.size).maxByOrNull { env[it] } ?: return null
    if (env[peakAt] < 1e-3) return null
    var i = peakAt
    while (i > 0 && env[i] > env[peakAt] * 0.3) i--
    return (from + i).toDouble() / rate
}
