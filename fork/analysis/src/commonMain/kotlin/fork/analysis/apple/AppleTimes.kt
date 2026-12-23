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

import fork.analysis.VocalSinger
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Analysis.BeatSide
import fork.automix.plan.ForkV2Analysis.LocalGrid
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Apple's analysis read in place of our models, and only when its beats prove to lie on our copy. The rules and their
 * numbers are the rulebook's (spec/automix/apple-analysis.md, rules 4 and 5), measured on 315 songs.
 */
object AppleTimes {
    /** Added to the analysis' version; a change to these rules raises it. */
    const val VERSION = "+apple3"

    /** Our time is Apple's plus [offsetSec]; null: not our copy, or not to be trusted. */
    class Answer(val offsetSec: Double?, val why: String)

    fun check(apple: AppleSong, onsets: OnsetEnvelope.Curve, durationSec: Double): Answer {
        val beats = apple.beats
        if (beats.size < FEWEST_BEATS) return Answer(null, "it has no beat grid")
        val beat = beatLength(beats)
        if (60 / beat !in 40.0..220.0) return Answer(null, "its tempo is out of range")
        if (abs(durationSec - apple.durationSec) > LENGTH_SEC) return Answer(null, "its copy is another length")
        val best = bestShift(onsets, beats, beat)
        if (!best.height.isFinite()) return Answer(null, "our copy is too short")
        if (abs(best.shift) <= NEAR_SEC) return Answer(best.shift, "on its times")
        val unmoved = onsets.at(beats, 0.0)
        val head = beats.filter { it < EDGE_SEC }.toDoubleArray()
        val tail = beats.filter { it > onsets.end - EDGE_SEC }.toDoubleArray()
        if (best.height >= CLEARLY * unmoved && head.size >= FEWEST_BEATS && tail.size >= FEWEST_BEATS) {
            // moved the same way at both ends, so not another cut
            val apart = abs(bestShift(onsets, head, beat).shift - bestShift(onsets, tail, beat).shift).mod(beat)
            if (min(apart, beat - apart) <= AGREE_SEC) return Answer(best.shift, "moved")
        }
        if (unmoved >= onsets.at(beats, beat / 2)) return Answer(0.0, "on its own times")
        return Answer(null, "its beats are not on our copy")
    }

    private class Shift(val shift: Double, val height: Double)

    /** The shift of up to half a beat at which [beats] meet the most sound; the middle of a flat top. */
    private fun bestShift(onsets: OnsetEnvelope.Curve, beats: DoubleArray, beat: Double): Shift {
        val shifts = List(floor(beat / STEP_SEC + 1e-9).toInt() + 1) { -beat / 2 + it * STEP_SEC }
        val heights = shifts.map { onsets.at(beats, it) }
        val top = heights.indices.maxByOrNull { heights[it].takeIf(Double::isFinite) ?: Double.NEGATIVE_INFINITY }!!
        val flat = shifts.indices.filter { abs(shifts[it] - shifts[top]) <= 0.015 + 1e-9 && heights[it] >= 0.99 * heights[top] }
        return Shift(if (flat.isEmpty()) shifts[top] else flat.map { shifts[it] }.average(), heights[top])
    }

    /**
     * Writes what Apple gives into [a], moved by [offset]; what it doesn't give stays empty for our models.
     * False: nothing of use.
     */
    fun write(apple: AppleSong, offset: Double, vocalWindows: List<Double>, a: ForkV2Analysis): Boolean {
        val length = a.durationSec
        val beats = apple.beats.map { it + offset }.filter { it in 0.0..length }.toDoubleArray()
        val bars = apple.bars.map { it + offset }.toDoubleArray()
        val headTo = min(length, WINDOW_SEC)
        val tailFrom = max(0.0, length - WINDOW_SEC)
        val whole = grid(beats, bars) ?: return false
        // a tempo that moves fits no single grid: then the opening's
        val head = whole.takeIf(::steady) ?: grid(beats.filter { it <= headTo }.toDoubleArray(), bars)?.takeIf(::steady)
        if (head != null) {
            a.bpm = head.bpm
            a.beatIntervalSec = head.beatIntervalSec
            a.firstDownbeatSec = head.firstDownbeatSec
            a.gridConfidence = head.gridConfidence
            a.headBeats = side(beats, bars, 0.0, headTo)
        }
        val tail = grid(beats.filter { it >= tailFrom }.toDoubleArray(), bars)?.takeIf(::steady)
        if (tail != null && length > WINDOW_SEC) {
            a.tailBeats = side(beats, bars, tailFrom, length)
            a.tailGrid = tail
        }
        writeKey(apple, a)
        apple.vocals?.let { voices -> vocalWindows.mapTo(a.vocals) { voice(voices, offset, it) } }
        return true
    }

    private fun steady(grid: LocalGrid) = grid.gridConfidence >= STEADY

    /** The straight line through the beats; its confidence is the share of beats within a tenth of a beat of it. */
    internal fun grid(beats: DoubleArray, bars: DoubleArray): LocalGrid? {
        if (beats.size < FEWEST_BEATS) return null
        val rough = beatLength(beats)
        val index = IntArray(beats.size)
        for (i in 1 until beats.size) index[i] = index[i - 1] + max(1, halfUp((beats[i] - beats[i - 1]) / rough))
        val middle = index.average()
        val centre = beats.average()
        var up = 0.0
        var along = 0.0
        for (i in beats.indices) {
            up += (index[i] - middle) * (beats[i] - centre)
            along += (index[i] - middle) * (index[i] - middle)
        }
        val beat = up / along
        val zero = centre - beat * middle
        val votes = IntArray(4)
        for (bar in bars) if (bar in beats.first() - beat / 2..beats.last() + beat / 2) votes[halfUp((bar - zero) / beat).mod(4)]++
        val place = votes.indices.maxBy { votes[it] }
        var first = ceil((beats.first() - zero) / beat - 0.5).toInt()
        while (first.mod(4) != place) first++
        return LocalGrid().apply {
            bpm = 60 / beat
            beatIntervalSec = beat
            firstDownbeatSec = zero + beat * first
            gridConfidence = beats.indices.count { abs(beats[it] - zero - beat * index[it]) <= beat / 10 }.toDouble() / beats.size
        }
    }

    private fun side(all: DoubleArray, bars: DoubleArray, from: Double, to: Double): BeatSide? {
        val within = all.filter { it in from..to }
        if (within.size < 8) return null
        val beat = beatLength(within.toDoubleArray())
        return BeatSide().apply {
            beats = within.toDoubleArray()
            downbeats = bars.toList().mapNotNull { bar -> within.minBy { abs(it - bar) }.takeIf { abs(it - bar) <= beat / 2 } }.distinct().toDoubleArray()
            bpm = 60 / beat
            val even = within.zipWithNext().count { (x, y) -> abs(y - x - beat) <= beat / 10 }
            confidence = min(0.95, 0.35 + 0.6 * even / (within.size - 1))
        }
    }

    /** The median gap, without gaps more than a fifth off it. */
    private fun beatLength(beats: DoubleArray): Double {
        val gaps = beats.asList().zipWithNext { x, y -> y - x }
        val rough = median(gaps)
        val usual = gaps.filter { abs(it - rough) <= rough * 0.2 }
        return median(if (usual.size >= 4) usual else gaps)
    }

    private fun median(values: List<Double>): Double {
        val s = values.sorted()
        return (s[(s.size - 1) / 2] + s[s.size / 2]) / 2
    }

    private fun writeKey(apple: AppleSong, a: ForkV2Analysis) {
        val tonic = apple.tonic?.trim().orEmpty()
        val base = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)[tonic.firstOrNull()?.uppercaseChar()] ?: return
        val major = when (apple.mode) { "major" -> true; "minor" -> false; else -> return }
        val root = tonic.drop(1).fold(base) { n, c -> when (c) { '#', '♯' -> n + 1; 'b', '♭' -> n - 1; else -> return } }.mod(12)
        a.keyName = "${ROOTS[root]} ${if (major) "major" else "minor"}"
        a.camelotLetter = if (major) 'B' else 'A'
        a.camelotNum = ((if (major) 8 else 5) + 7 * root - 1).mod(12) + 1
        a.keyConfidence = KEY_CONFIDENCE
    }

    internal fun voice(voices: List<AppleSong.Voice>, offset: Double, from: Double, seconds: Double = VocalSinger.WINDOW_SEC) =
        ForkV2Analysis.VocalWindow().apply {
            startSec = from
            fps = VOICE_FPS
            curve = FloatArray((seconds * VOICE_FPS).toInt() + 1) { i ->
                val t = from + i / VOICE_FPS - offset
                voices.filter { t >= it.from && t < it.to }.maxOfOrNull { STRENGTHS[it.strength] ?: 0f } ?: 0f
            }
        }

    private const val FEWEST_BEATS = 16
    private const val LENGTH_SEC = 2.5
    private const val STEP_SEC = 0.005
    private const val NEAR_SEC = 0.02
    private const val CLEARLY = 1.7
    private const val AGREE_SEC = 0.05
    private const val EDGE_SEC = 60.0
    private const val WINDOW_SEC = 59.0
    private const val STEADY = 0.6
    private const val KEY_CONFIDENCE = 0.8
    private const val VOICE_FPS = 10.0
    private val ROOTS = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

    /** On our vocal curve's scale, where 0.25 and over counts as sung. */
    private val STRENGTHS = mapOf("very-low" to 0.05f, "low" to 0.3f, "medium" to 0.4f, "high" to 0.7f, "very-high" to 0.9f)
}
