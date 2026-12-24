/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow

/**
 * No hole in the middle of a mix: the playing song's bass had stopped before the next one's came (Glad You Came ->
 * Cinderella, 8.5 s with neither). Automix's own blend or muffle with [LONGEST_SEC] or more of that is planned again,
 * leaving some bars earlier or coming in elsewhere ([close]), and once more with at most [SHORT_BARS] bars. A new plan is
 * taken only when it halves the gap ([better]). versions.md "The quiet gap" [all].
 */
internal object ForkV2QuietGap {
    /** A bass curve's value under which the bass counts as not there. */
    private const val BASS = 0.3
    private const val LONGEST_SEC = 4.0

    /** How long after the blend the next song's bass may still be missing. */
    private const val AFTER_SEC = 16.0
    private const val STEP_SEC = 0.25
    private const val REACH_SEC = 24.0
    private const val ENTRY_BARS = 16
    private const val PER_BAR_EARLIER = 0.5
    private const val PER_BAR_MOVED = 0.25
    private const val SHORT_BARS = 4

    private fun movable(p: ForkV2Planner.Plan): Boolean =
        p.style == "blend" && (p.shape == null || p.shape == "muffle") && !p.fallback && !p.handoff && !p.bridge

    /** [p], or a plan like it without the hole. [again] plans the pair with the search on, at most that many bars long (0: any length, the curator blend too). */
    fun better(
        p: ForkV2Planner.Plan, s: ForkV2Planner.Settings, from: ForkV2Analysis?, to: ForkV2Analysis?, ov: ForkV2MixOverride?,
        again: (mostBars: Int) -> ForkV2Planner.Plan,
    ): ForkV2Planner.Plan {
        // nothing the user picked: no saved mix, no length asked for
        if (s.version != 3 || s.bars > 0 || ov != null || from == null || to == null || !movable(p)) return p
        val gap = heard(p, from, to)
        if (gap.isNaN() || gap < LONGEST_SEC) return p
        val sung = max(ForkV2Planner.REROUTE_OVERLAP, p.clash) + 1e-9
        for (mostBars in intArrayOf(0, SHORT_BARS)) {
            val q = again(mostBars)
            if (!movable(q) || q.clash > sung) continue
            val left = heard(q, from, to)
            if (left <= gap / 2) return q.also { it.quietGap = ForkV2Planner.QuietGap(gap, left) }
        }
        return p
    }

    /** The longest stretch of [p] as it plays, to [AFTER_SEC] past it, with neither song's bass heard; NaN without bass curves. */
    fun heard(p: ForkV2Planner.Plan, from: ForkV2Analysis, to: ForkV2Analysis): Double {
        if (!measured(from) || !measured(to)) return Double.NaN
        val out = p.curves?.out
        val into = p.curves?.`in`
        return longest(p.durationSec) { x ->
            val b = bassAt(to, p.mixInTrackTime + x * p.rate)
            if (x < p.durationSec) max(bassAt(from, p.mixOutTrackTime + x) * level(out, x), b * level(into, x)) else b
        }
    }

    /**
     * [spot] moved to where the gap is shortest: the exit up to [REACH_SEC] earlier, the entry up to [ENTRY_BARS] bars
     * either way, both singing no more than before. [spot] itself when its gap is short or nothing halves it.
     */
    fun close(
        cur: ForkV2Analysis, next: ForkV2Analysis, fromGrid: ForkV2Planner.Grid, toGrid: ForkV2Planner.Grid, spot: ForkV2Planner.Reroute,
        outSpan: Double, inPerOut: Double, bars: Int, earliestOut: Double, sung: ForkV2Planner.Sung,
    ): ForkV2Planner.Reroute {
        if (!measured(cur) || !measured(next)) return spot
        fun swapAt(mixOut: Double) = if (bars >= 2) ForkV2Planner.vocalSafeSwap(cur, mixOut, outSpan, bars, sung.out).at else 0.5
        val gap = planned(cur, next, spot.mixOut, spot.mixIn, outSpan, inPerOut, swapAt(spot.mixOut))
        if (gap < LONGEST_SEC) return spot
        val lastEntry = if (next.durationSec > 0) next.durationSec * ForkV2Planner.MAX_IN_SKIP else Double.POSITIVE_INFINITY
        val mostSung = max(ForkV2Planner.REROUTE_OVERLAP, spot.clash)
        var best = spot
        var bestCost = Double.POSITIVE_INFINITY
        var earlier = 0
        while (earlier * fromGrid.barSec <= REACH_SEC) {
            val mixOut = spot.mixOut - earlier * fromGrid.barSec
            if (mixOut < earliestOut) break
            val swap = swapAt(mixOut)
            for (moved in -ENTRY_BARS..ENTRY_BARS) {
                val mixIn = spot.mixIn + moved * toGrid.barSec
                if (mixIn < toGrid.downbeatSec - 1e-6 || mixIn > lastEntry) continue
                val left = planned(cur, next, mixOut, mixIn, outSpan, inPerOut, swap)
                val cost = left + earlier * PER_BAR_EARLIER + abs(moved) * PER_BAR_MOVED
                if (left > gap / 2 || cost >= bestCost - 1e-9) continue
                val both = ForkV2Planner.vocalOverlap(cur, next, mixOut, outSpan, mixIn, inPerOut, sung)
                if (both.isNaN() || both > mostSung) continue
                bestCost = cost
                best = ForkV2Planner.Reroute().also {
                    it.mixOut = mixOut
                    it.mixIn = mixIn
                    it.clash = both
                    it.by = spot.by
                    it.rerouted = spot.rerouted
                }
            }
            earlier++
        }
        return best
    }

    /** The gap of a blend not built yet: the playing song's bass until the swap, the next one's from it. */
    private fun planned(cur: ForkV2Analysis, next: ForkV2Analysis, mixOut: Double, mixIn: Double, outSpan: Double, inPerOut: Double, swapAt: Double): Double =
        longest(outSpan) { x ->
            if (x < swapAt * outSpan) ForkV2Planner.bassMean(cur, mixOut + x, mixOut + x + STEP_SEC)
            else ForkV2Planner.bassMean(next, mixIn + x * inPerOut, mixIn + (x + STEP_SEC) * inPerOut)
        }

    /** The longest run of steps under [BASS]; one past the curve's end (NaN) breaks it. */
    private inline fun longest(spanSec: Double, bass: (Double) -> Double): Double {
        var run = 0.0
        var longest = 0.0
        var x = 0.0
        while (x < spanSec + AFTER_SEC) {
            run = if (bass(x) < BASS) run + STEP_SEC else 0.0
            longest = max(longest, run)
            x += STEP_SEC
        }
        return longest
    }

    private fun measured(a: ForkV2Analysis): Boolean = a.bassCurve?.values?.isNotEmpty() == true

    private fun bassAt(a: ForkV2Analysis, t: Double): Double {
        val c = a.bassCurve!!
        val i = floor((t - c.start) / c.step)
        return if (i >= 0 && i < c.values.size) c.values[i.toInt()].toDouble() else 0.0
    }

    private fun level(curves: Map<String, Array<DoubleArray>>?, x: Double): Double = 10.0.pow(at(curves?.get("bassDb"), x, 0.0) / 20) * at(curves?.get("gain"), x, 1.0)

    private fun at(points: Array<DoubleArray>?, x: Double, without: Double): Double =
        if (points.isNullOrEmpty()) without else (points.lastOrNull { it[0] <= x } ?: points[0])[1]
}
