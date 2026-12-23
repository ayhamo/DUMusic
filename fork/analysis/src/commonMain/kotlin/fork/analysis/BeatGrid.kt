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

import fork.automix.plan.ForkV2Analysis.BeatSide
import fork.automix.plan.ForkV2Analysis.LocalGrid
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** From the beat model's two curves (50 values a second, over 0 = likely) to beats, bars and one steady grid. */
internal object BeatGrid {
    private const val FRAMES_A_SECOND = 50.0
    private const val FEWEST_BEATS = 8
    private val TEMPOS = 40.0..220.0

    /** The beats of a stretch that starts at song second [from], or null when there is no beat to follow. */
    fun beats(beat: FloatArray, bar: FloatArray, from: Double): BeatSide? {
        val peaks = peaks(beat)
        val times = DoubleArray(peaks.size) { from + peaks[it] / FRAMES_A_SECOND }
        if (times.size < FEWEST_BEATS) return null
        val tempo = tempo(times)
        if (tempo !in TEMPOS) return null
        val bars = peaks(bar).map { f -> times.minBy { abs(it - (from + f / FRAMES_A_SECOND)) } }
        return BeatSide().apply {
            beats = times
            downbeats = bars.distinct().sorted().toDoubleArray()
            bpm = tempo
            confidence = confidence(times, peaks.map { beat[it.roundToInt().coerceIn(beat.indices)].toDouble() })
        }
    }

    /** Local maxima over seven frames, neighbours of equal height joined, placed between frames by a parabola. */
    fun peaks(curve: FloatArray): List<Double> {
        val tops = curve.indices.filter { i -> curve[i] > 0 && (maxOf(0, i - 3)..minOf(curve.lastIndex, i + 3)).none { curve[it] > curve[i] } }
        val joined = ArrayList<Int>()
        var i = 0
        while (i < tops.size) {
            var mean = tops[i].toDouble()
            var count = 1
            while (i + 1 < tops.size && tops[i + 1] - mean <= 1) mean += (tops[++i] - mean) / ++count
            joined += floor(mean + 0.5).toInt()
            i++
        }
        return joined.map { f ->
            if (f == 0 || f == curve.lastIndex) return@map f.toDouble()
            val left = curve[f - 1].toDouble()
            val right = curve[f + 1].toDouble()
            val bend = left - 2 * curve[f] + right
            if (abs(bend) <= 1e-9) f.toDouble() else f + ((left - right) / 2 / bend).coerceIn(-0.5, 0.5)
        }
    }

    /** Beats a minute. A stretch heard at double time is halved, not thrown away. 0: none. */
    fun tempo(beats: DoubleArray): Double {
        val gaps = gaps(beats)
        val rough = median(gaps)
        if (rough <= 0) return 0.0
        val steady = gaps.filter { abs(it - rough) <= rough * 0.2 }
        var bpm = 60 / median(if (steady.size >= 4) steady else gaps)
        while (bpm > TEMPOS.endInclusive) bpm /= 2
        return bpm
    }

    /** 0.35 to 0.95: how even the beats are and how sure the model was of them. */
    private fun confidence(beats: DoubleArray, heights: List<Double>): Double {
        val gaps = gaps(beats)
        val usual = median(gaps)
        val even = gaps.count { abs(it - usual) <= usual * 0.1 }.toDouble() / gaps.size
        val sure = 1 / (1 + exp(0.5 - median(heights)))
        return (0.35 + 0.4 * even + 0.25 * sure).coerceAtMost(0.95)
    }

    /** One steady grid through the beats, at 70 to 180 beats a minute; its confidence runs from 0 to 1. */
    fun grid(side: BeatSide): LocalGrid {
        val beat = inUsualRange(steadyBeat(side.beats))
        return LocalGrid().apply {
            bpm = 60 / beat
            beatIntervalSec = beat
            firstDownbeatSec = side.downbeats.firstOrNull() ?: side.beats.first()
            gridConfidence = ((side.confidence - 0.35) / 0.6).coerceIn(0.0, 1.0)
        }
    }

    /** The beat length at which all beats fall closest to the same place in the beat. */
    private fun steadyBeat(beats: DoubleArray): Double {
        var best = median(gaps(beats))
        var agreement = -1.0
        fun search(from: Double, to: Double, steps: Int) {
            for (k in 0..steps) {
                val beat = from + (to - from) * k / steps
                var x = 0.0
                var y = 0.0
                for (t in beats) {
                    x += cos(2 * PI * t / beat)
                    y += sin(2 * PI * t / beat)
                }
                val r = hypot(x, y)
                if (r > agreement) {
                    agreement = r
                    best = beat
                }
            }
        }
        val rough = best
        search(rough * 0.96, rough * 1.04, 400)
        val close = best
        search(close * 0.9998, close * 1.0002, 40)
        return best
    }

    private fun inUsualRange(beatSec: Double): Double {
        var beat = beatSec
        while (60 / beat < 70) beat /= 2
        while (60 / beat > 180) beat *= 2
        return beat
    }

    private fun gaps(beats: DoubleArray) = beats.asList().zipWithNext { a, b -> b - a }

    private fun median(values: List<Double>) = if (values.isEmpty()) 0.0 else values.sorted()[values.size / 2]
}
