/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Where Auto's own beat-matched blend goes: every exit, entry and length of a pair scored together, the best one taken.
 * Each score weighs what a listener would notice: the length, a section change at either end, a natural entry, both songs
 * singing, a stretch without bass, and how much of either song is cut.
 */
internal object ForkV2BestSpot {
    class Spot(val bars: Int, val mixOut: Double, val mixIn: Double, val clash: Double, val score: Double)

    /** What a blend of 8 and 4 bars is worth. Never 16: two songs play over each other for too long (the user, 2026-12-24). */
    private class Lengths(val of8: Double, val of4: Double) {
        fun of(bars: Int) = if (bars == 8) of8 else of4
    }

    private val USUAL = Lengths(1.2, 0.7)

    /** Both songs calm where they meet, or a long intro to blend over. */
    private val CALM = Lengths(1.2, 0.6)

    /** Keys or sub-bass styles that clash. */
    private val CLASHING = Lengths(0.6, 0.8)

    private const val STEP_SEC = 0.1
    private const val LONGEST_SEC = 34.0
    private const val MOST_LOST_SEC = 24.0
    private const val LAST_ENTRY_SEC = 60.0

    /** A searched blend starts this far into the song or later (the user, 2026-12-24). */
    private const val LAST_PART = 0.7
    private const val BASS = 0.3

    /** A song at full strength: over this share of its usual level. */
    private const val FULL = 0.6

    /** How long after the blend the next song's bass may still be missing. */
    private const val AFTER_SEC = 8.0

    /** A pair's spots, best first, and what they were scored on. */
    private class Scored(val on: List<Any?>, val curves: List<Any>, val spots: List<Spot>)

    private const val PAIRS_KEPT = 8
    private val kept = MutableStateFlow<List<Scored>>(emptyList())

    /** Tests: how many pairs were scored. */
    internal var searches = 0
        private set

    /** Both songs have the two curves the scores read. */
    fun canSearch(cur: ForkV2Analysis, next: ForkV2Analysis): Boolean =
        listOf(cur, next).all { it.loudnessCurve?.values?.isNotEmpty() == true && it.bassCurve?.values?.isNotEmpty() == true }

    /**
     * The best spot leaving at [earliestOut] or later; null when there is none (or not [canSearch]). [inPerOut]: the next
     * song's seconds in one of the playing song's; [clashing]: the keys or the sub-bass styles clash; [apart]: the keys are
     * ([ForkV2Planner.keysApart]), and the time both songs are at full strength costs; [bars]: the only length to try,
     * 0 for the best. Planning asks about once a second, so a pair is scored once and kept.
     */
    fun find(
        cur: ForkV2Analysis, next: ForkV2Analysis, g: ForkV2Planner.Grid, tg: ForkV2Planner.Grid, inPerOut: Double,
        earliestOut: Double, clashing: Boolean, apart: Boolean, bars: Int, sung: ForkV2Planner.Sung,
    ): Spot? {
        if (!canSearch(cur, next)) return null
        val curves = listOf(cur.loudnessCurve!!.values, next.loudnessCurve!!.values)
        val on = listOf(g.downbeatSec, g.barSec, tg.downbeatSec, tg.barSec, inPerOut, clashing, apart, bars, cur.durationSec, sung.out?.map { it.toList() }, sung.`in`?.map { it.toList() })
        val known = kept.value.firstOrNull { k -> k.curves.indices.all { k.curves[it] === curves[it] } && k.on == on }
        val scored = known ?: Scored(on, curves, score(cur, next, g, tg, inPerOut, clashing, apart, bars, sung)).also { s -> kept.update { (listOf(s) + it).take(PAIRS_KEPT) } }
        return scored.spots.firstOrNull { it.mixOut >= earliestOut }
    }

    private fun score(
        cur: ForkV2Analysis, next: ForkV2Analysis, g: ForkV2Planner.Grid, tg: ForkV2Planner.Grid, inPerOut: Double, clashing: Boolean, apart: Boolean, setBars: Int,
        sung: ForkV2Planner.Sung,
    ): List<Spot> {
        searches++
        val dur = cur.durationSec
        val end = ForkV2Planner.audibleEnd(cur)
        val lastEntry = min(next.durationSec * ForkV2Planner.MAX_IN_SKIP, LAST_ENTRY_SEC)
        val out = Heard(cur, dur, sung.out)
        val into = Heard(next, lastEntry + (max(LONGEST_SEC, setBars * g.barSec) + AFTER_SEC) * inPerOut, sung.`in`)
        val intro = if (next.introEndSec.isNaN()) 0.0 else next.introEndSec
        val fullEnergy = ForkV2Planner.phraseAtOrAfter(tg, max(intro, tg.downbeatSec))
        val lengths = when {
            clashing -> CLASHING
            ForkV2Planner.bothCalm(cur, next, g, tg.downbeatSec) || intro - tg.downbeatSec >= ForkV2Planner.LONG_INTRO_BARS * tg.barSec -> CALM
            else -> USUAL
        }
        val spots = ArrayList<Spot>()
        for (bars in if (setBars > 0) intArrayOf(setBars) else intArrayOf(8, 4)) {
            val span = bars * g.barSec
            if (setBars == 0 && tooLong(bars, span, cur, next)) continue
            // never where the blend would run past the next song's end
            val entries = entries(tg, fullEnergy - span * inPerOut, min(lastEntry, next.durationSec - 0.3 - span * inPerOut))
            var mixOut = ForkV2Planner.downbeatAtOrBefore(g, min(end + 0.25, dur - 0.3) - span)
            // in the last 30% of the song; a set length too long for that starts as late as it fits
            val late = dur * LAST_PART
            val firstOut = if (setBars > 0) max(dur / 2, min(late, mixOut)) else late
            while (mixOut >= firstOut && end - mixOut - span <= MOST_LOST_SEC) {
                val blendEnd = mixOut + span
                val cut = ForkV2Planner.voiceRisk(cur, blendEnd - 1.5, blendEnd, sung.out)
                val exit = lengths.of(bars) + 0.6 * sectionChange(cur, mixOut) + 0.4 * sectionChange(cur, blendEnd) -
                    0.03 * max(0.0, end - blendEnd - 6) - (if (cut.isNaN()) 0.0 else 0.6 * cut)
                for ((mixIn, natural) in entries) {
                    val clash = bothSing(out, into, mixOut, mixIn, span, inPerOut)
                    if (clash > ForkV2Planner.V2_CLASH_MAX) continue
                    val entry = natural - 0.03 * max(0.0, mixIn - tg.downbeatSec - 16) - 0.1 * max(0.0, mixIn - 30) - 0.06 * max(0.0, into.sungBefore(mixIn) - 1)
                    val score = exit + entry - 5 * clash - 0.2 * max(0.0, noBass(out, into, mixOut, mixIn, span, inPerOut) - 2) -
                        (if (apart) 0.2 * bothFull(out, into, mixOut, mixIn, span, inPerOut) else 0.0)
                    spots += Spot(bars, mixOut, mixIn, clash, score)
                }
                mixOut -= g.barSec
            }
        }
        // equal scores: the first one tried
        return spots.sortedByDescending { jround(it.score * 1e6) }
    }

    private fun tooLong(bars: Int, span: Double, cur: ForkV2Analysis, next: ForkV2Analysis) =
        ForkV2Planner.effectiveBlendBars(bars, cur.gridConfidence, next.gridConfidence) < bars || span > LONGEST_SEC || span > next.durationSec * ForkV2Planner.MAX_NEXT_SHARE

    /** Where the next song can come in, with what a natural entry is worth: [landing] on its full energy, or its first downbeat. */
    private fun entries(tg: ForkV2Planner.Grid, landing: Double, last: Double): List<Pair<Double, Double>> {
        val worth = ArrayList<Pair<Double, Double>>()
        fun add(t: Double, value: Double) {
            if (t >= tg.downbeatSec - 1e-6 && t <= last + 1e-6) worth += t to value
        }
        add(landing, 0.4)
        add(tg.downbeatSec, 0.3)
        for (bars in intArrayOf(-8, -4, 4, 8)) {
            add(landing + bars * tg.barSec, 0.0)
            add(tg.downbeatSec + abs(bars) * tg.barSec, 0.0)
        }
        return worth
    }

    /** 0 to 1: how much the song's energy and bass differ between the 2 s before [t] and the 2 s after it. */
    private fun sectionChange(a: ForkV2Analysis, t: Double): Double {
        val level = ForkV2Planner.usualLevel(a)
        fun energy(from: Double) = min(1.5, or0(ForkV2Planner.ampMean(a, from, from + 2)) / level)
        fun bass(from: Double) = min(1.5, or0(ForkV2Planner.bassMean(a, from, from + 2)))
        return min(1.0, (abs(energy(t) - energy(t - 2)) / 1.5 * 0.65 + abs(bass(t) - bass(t - 2)) / 1.5 * 0.35) / 0.3)
    }

    /** The share of the blend both sing; 0 when under half of it is known. */
    private fun bothSing(out: Heard, into: Heard, mixOut: Double, mixIn: Double, span: Double, inPerOut: Double): Double {
        var known = 0
        var both = 0
        var t = 0.0
        while (t < span) {
            val a = out.sung(mixOut + t)
            val b = into.sung(mixIn + t * inPerOut)
            if (a != null && b != null) {
                known++
                if (a && b) both++
            }
            t += STEP_SEC
        }
        return if (known >= span / STEP_SEC / 2) both / known.toDouble() else 0.0
    }

    /** The longest stretch in seconds without bass: the playing song's to the middle of the blend, the next one's from there. */
    private fun noBass(out: Heard, into: Heard, mixOut: Double, mixIn: Double, span: Double, inPerOut: Double): Double {
        var run = 0
        var longest = 0
        var t = 0.0
        while (t < span + AFTER_SEC) {
            run = if (if (t < span / 2) out.bass(mixOut + t) else into.bass(mixIn + t * inPerOut)) 0 else run + 1
            longest = max(longest, run)
            t += STEP_SEC
        }
        return longest * STEP_SEC
    }

    /** The seconds of the blend in which both songs are at full strength. */
    private fun bothFull(out: Heard, into: Heard, mixOut: Double, mixIn: Double, span: Double, inPerOut: Double): Double =
        (0 until ceil(span / STEP_SEC - 1e-6).toInt()).count { k ->
            out.full.getOrElse(floor(mixOut / STEP_SEC + k).toInt()) { false } && into.full.getOrElse(floor(mixIn / STEP_SEC + k * inPerOut).toInt()) { false }
        } * STEP_SEC

    /** What a song sounds like every [STEP_SEC] of its first [sec] seconds. */
    private class Heard(a: ForkV2Analysis, sec: Double, spans: Array<DoubleArray>?) {
        private val steps = ceil(sec / STEP_SEC).toInt() + 2
        private val sung = Array(steps) { i -> ForkV2Planner.vocalAt(a, i * STEP_SEC, spans).let { if (it.isNaN()) null else it >= ForkV2Planner.VOCAL_SUNG } }
        private val bass = BooleanArray(steps) { i -> ForkV2Planner.bassMean(a, i * STEP_SEC, i * STEP_SEC + STEP_SEC) >= BASS }

        /** Where it is at full strength. */
        val full by lazy {
            val usual = ForkV2Planner.usualLevel(a)
            BooleanArray(steps) { i -> ForkV2Planner.ampMean(a, i * STEP_SEC, i * STEP_SEC + STEP_SEC) > FULL * usual }
        }

        private val sungSteps = sung.runningFold(0) { n, sings -> if (sings == true) n + 1 else n }

        /** The seconds it sings before [t]: lost when it comes in there. */
        fun sungBefore(t: Double): Double = sungSteps[jround(t / STEP_SEC).toInt().coerceIn(0, steps)] * STEP_SEC

        /** Null: not known. */
        fun sung(t: Double): Boolean? = sung.getOrNull(floor(t / STEP_SEC).toInt())

        fun bass(t: Double): Boolean = bass.getOrElse(floor(t / STEP_SEC).toInt()) { false }
    }

    private fun or0(v: Double) = if (v.isNaN()) 0.0 else v
}
