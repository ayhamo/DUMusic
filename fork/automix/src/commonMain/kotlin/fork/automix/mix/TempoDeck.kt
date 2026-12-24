/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.mix

import fork.automix.plan.ForkV2Mix
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sqrt

/**
 * One song played along a plan's beat knots with its pitch kept: a WSOLA whose grains are placed from the knots, never
 * from each other, so an error can't add up. Each grain may move [tolerance] frames to continue the one before it. At
 * rate 1 the output is the source sample for sample, which is what makes both hand-overs clean.
 *
 * Frames are at [rate]; mix frame 0 is the plan's mix second 0. What is rendered is
 * played at [pace] afterwards, so a mix second has that many times more frames.
 * [jumpsHeld]: where the deck's cue jumps go to is in memory already, so only the way to the first one is still needed.
 */
class TempoDeck(
    private val pcm: SongPcm,
    private val deck: ForkV2Mix.Deck,
    private val rate: Int,
    private val pace: Double = 1.0,
    private val jumpsHeld: Boolean = false,
) {
    /** Mix frames in a mix second. */
    private val perSec = rate * pace
    val hop = (rate / 48).coerceAtLeast(64)
    private val window = FloatArray(hop * 2) { (0.5 - 0.5 * cos(PI * it / hop)).toFloat() }
    private val tolerance = (rate * TOLERANCE_SEC).toInt().coerceAtLeast(8)

    // the two newest grains: [k - 1, k], and where each reads from. A grain reads straight on, also past a loop's end:
    // the loop starts again with the next grain, faded in as every grain is
    private var k = Long.MIN_VALUE
    private var older = 0L
    private var newer = 0L

    /** The song frame the plan wants heard at mix frame [t]. */
    fun wanted(t: Double): Double = deck.jumpedAt(t / perSec) * rate

    /** The first song frame not needed to play up to mix frame [t]. */
    fun needs(t: Long): Long {
        val jump = deck.jumps.firstOrNull()?.at
        if (jumpsHeld && jump != null && jump <= (t + 2 * hop) / perSec) return (deck.unwrappedAt(jump) * rate).toLong() + 2 * hop + 2 * tolerance
        // (a grain may already belong to a jump one hop after its middle)
        val last = max(wanted((t + hop).toDouble()), placed((t + hop).toDouble()))
        val loopEnd = if (deck.loopB > deck.loopA && deck.release > last / rate) deck.loopB * rate else Double.MAX_VALUE
        return min(last, loopEnd).toLong() + 2 * hop + 2 * tolerance
    }

    /** The song frame really playing at the last mix frame rendered, plus one: at rate 1, what comes next. */
    var next = 0L
        private set

    /** Writes [frames] stereo frames from mix frame [at] over [out]. Blocks must follow each other. */
    fun render(at: Long, frames: Int, out: FloatArray) {
        for (n in 0 until frames) {
            val f = at + n
            val grain = f.floorDiv(hop.toLong())
            if (grain != k) advance(grain)
            val i = (f - grain * hop).toInt()
            val a = newer + i
            val b = older + i + hop
            val wa = window[i]
            val wb = window[i + hop]
            out[2 * n] = pcm.left(a) * wa + pcm.left(b) * wb
            out[2 * n + 1] = pcm.right(a) * wa + pcm.right(b) * wb
        }
        next = newer + (at + frames - k * hop)
    }

    private fun advance(grain: Long) {
        if (grain != k + 1) newer = target(grain - 1).roundToLong()
        older = newer
        newer = place(grain, older)
        k = grain
    }

    /**
     * The song frame for the middle of a grain at mix frame [t]. A grain still heard after a cue jump is the new place's:
     * the fade between the two is over at the jump, and the beat jumped to comes whole.
     */
    private fun placed(t: Double): Double = deck.jumpedAt(t / perSec, hop / perSec) * rate

    /** Where grain [g] starts so that its middle is heard where the knots say, a loop's rounds taken off. */
    private fun target(g: Long): Double {
        val middle = placed(((g + 1) * hop).toDouble())
        val rounds = deck.rounds(middle / rate)
        return middle - hop - if (rounds > 0) rounds * (deck.loopB - deck.loopA) * rate else 0.0
    }

    private fun place(g: Long, previous: Long): Long {
        val target = target(g)
        val natural = previous + hop
        val gap = abs(target - natural)
        val speed = deck.rateAt((g + 1) * hop / perSec) / pace
        return when {
            gap <= 1.0 -> natural
            abs(speed - 1.0) < 1e-6 && gap <= tolerance -> natural
            gap > tolerance * 4.0 || speed <= 0.0 -> target.roundToLong()
            else -> search(natural, target.roundToLong())
        }
    }

    private val ref = FloatArray(hop)
    private val near = FloatArray(hop + 2 * tolerance + 1)

    /** The start within [tolerance] of [around] that best continues the last grain ([natural]); on a tie the plan's own. */
    private fun search(natural: Long, around: Long): Long {
        for (i in ref.indices) ref[i] = pcm.mono(natural + i)
        for (i in near.indices) near[i] = pcm.mono(around - tolerance + i)
        var best = tolerance
        var bestScore = score(best, 4)
        for (lag in 0..2 * tolerance) {
            val s = score(lag, 4)
            if (s > bestScore + 1e-9) {
                bestScore = s
                best = lag
            }
        }
        val coarse = best
        bestScore = score(best, 1)
        for (lag in (coarse - 2).coerceAtLeast(0)..(coarse + 2).coerceAtMost(2 * tolerance)) {
            val s = score(lag, 1)
            if (s > bestScore + 1e-9) {
                bestScore = s
                best = lag
            }
        }
        return around - tolerance + best
    }

    /** How well the grain at [lag] matches, less the further it is off the plan (at most [OFF_PLAN]). */
    private fun score(lag: Int, stride: Int): Double {
        var dot = 0.0
        var energy = 0.0
        var i = 0
        while (i < hop) {
            val c = near[lag + i].toDouble()
            dot += ref[i] * c
            energy += c * c
            i += stride
        }
        if (energy <= 1e-12) return 0.0
        val off = (lag - tolerance).toDouble() / tolerance
        return dot / sqrt(energy) * (1 - OFF_PLAN * off * off)
    }

    private companion object {
        const val TOLERANCE_SEC = 0.005
        const val OFF_PLAN = 0.1
    }
}
