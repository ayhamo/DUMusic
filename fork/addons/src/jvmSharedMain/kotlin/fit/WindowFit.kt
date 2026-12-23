/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.fit

import kotlin.math.floor
import kotlin.math.ln1p
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Whether a copy is the recording YouTube plays, how far it is shifted, and how much louder it is: the
 * window check of the rulebook (`offset-map.md`).
 *
 * All sound is mono at [RATE]. `copyTime = youtubeTime + offsetSec`.
 */
object WindowFit {
    const val RATE = 22_050

    /** How much of the copy is read, and from where on it says nothing about the intro alone. */
    const val WINDOW_SEC = 12.0
    const val MIN_SCORE = 0.8

    private const val EDGE_SEC = 1.0
    private const val REACH_SEC = 15.0
    private const val FRAME_SEC = 0.01
    private const val FINE_RATE = 4_000
    private const val FINE_CUTOFF = 1_000.0
    private const val FINE_REACH = 80 // 20 ms
    private const val REACH_NEAR_SEC = 0.11
    private const val MIN_NEAR_SCORE = 0.2
    private const val SILENT = 1e-3
    private const val MIN_PAIRS = 200
    private const val MAX_BOOST_DB = 6.0

    /** @param gainDb what makes the copy as loud as YouTube's: any cut, or a boost of at most 6 dB. */
    data class Match(val offsetSec: Double, val gainDb: Double, val score: Double)

    /** The part of YouTube's audio that a window of the copy from [copyFromSec] is searched in: start and length. */
    fun youtubePart(copyFromSec: Double): Pair<Double, Double> {
        val from = max(0.0, floor(copyFromSec + EDGE_SEC - REACH_SEC) - 1)
        return from to copyFromSec + WINDOW_SEC - EDGE_SEC + REACH_SEC + 1 - from
    }

    /**
     * Null when they are not the same recording.
     *
     * @param youtube from [youtubeFromSec], as [youtubePart] says.
     * @param copy [WINDOW_SEC] of the copy from [copyFromSec].
     */
    fun match(youtube: FloatArray, youtubeFromSec: Double, copy: FloatArray, copyFromSec: Double): Match? {
        val frames = ((copy.size / RATE.toDouble() - 2 * EDGE_SEC) / FRAME_SEC).roundToInt()
        if (frames < MIN_PAIRS) return null
        val theirs = levels(youtube)
        val ours = levels(copy)
        // Where the copy's own time falls in YouTube's part when nothing is shifted.
        val straight = ((copyFromSec - youtubeFromSec) / FRAME_SEC).roundToInt()
        val edge = (EDGE_SEC / FRAME_SEC).roundToInt()
        val reach = (REACH_SEC / FRAME_SEC).roundToInt()
        val template = curve(ours).copyOfRange(edge, edge + frames)
        val coarse = best(template, curve(theirs), straight + edge - reach, straight + edge + reach, frames / 2) ?: return null
        if (coarse.score < MIN_SCORE) return null

        val place = (coarse.lag - edge) * FRAME_SEC // the copy's start, in YouTube's part
        val fine = fine(youtube, copy, place) ?: return null
        if (fine.score < MIN_SCORE) return null
        val found = youtubeFromSec + place + fine.at / FINE_RATE
        return Match(copyFromSec - found, gain(theirs, ours, coarse.lag - edge), fine.score)
    }

    /**
     * Where [copy] lies in [youtube] when it is known to [REACH_NEAR_SEC], for a copy that is another mix: its loudness
     * runs differently, but the instruments sit where they sit. Null when nothing in it is alike.
     *
     * @param offsetSec where it should be, as in [Match].
     */
    fun near(youtube: FloatArray, youtubeFromSec: Double, copy: FloatArray, copyFromSec: Double, offsetSec: Double): Double? {
        val place = copyFromSec - offsetSec - youtubeFromSec
        val found = fine(youtube, copy, place, (REACH_NEAR_SEC * FINE_RATE).roundToInt()) ?: return null
        return if (found.score < MIN_NEAR_SCORE) null else offsetSec - found.at / FINE_RATE
    }

    /** ±[reach] around [place], on both sounds cut to their lowest 1000 Hz. */
    private fun fine(youtube: FloatArray, copy: FloatArray, place: Double, reach: Int = FINE_REACH): Best? {
        val count = ((copy.size / RATE.toDouble() - 2 * EDGE_SEC) * FINE_RATE).roundToInt()
        val y = Resample.to(copy, RATE.toDouble(), FINE_RATE.toDouble(), FINE_CUTOFF, EDGE_SEC * FINE_RATE, count)
        val spare = reach + 4
        val a = Resample.to(youtube, RATE.toDouble(), FINE_RATE.toDouble(), FINE_CUTOFF, (place + EDGE_SEC) * FINE_RATE - spare, count + 2 * spare)
        val found = best(y, a, spare - reach, spare + reach, count) ?: return null
        return Best(found.lag, found.score, found.at - spare)
    }

    /** From the frames both have sound in; under 2 s of them say too little. */
    private fun gain(theirs: FloatArray, ours: FloatArray, lag: Int): Double {
        var pairs = 0
        var a = 0.0
        var b = 0.0
        for (i in ours.indices) {
            val other = theirs.getOrElse(i + lag) { 0f }
            if (ours[i] < SILENT || other < SILENT) continue
            pairs++
            a += other.toDouble() * other
            b += ours[i].toDouble() * ours[i]
        }
        return if (pairs < MIN_PAIRS) 0.0 else min(MAX_BOOST_DB, 10 * log10(a / b))
    }

    /** The loudness of every 10 ms. */
    private fun levels(x: FloatArray): FloatArray {
        val width = RATE * FRAME_SEC
        return FloatArray(floor(x.size / width).toInt()) { i ->
            val from = Math.round(i * width).toInt()
            val until = Math.round((i + 1) * width).toInt()
            var sum = 0.0
            for (k in from until until) sum += x[k].toDouble() * x[k]
            sqrt(sum / (until - from)).toFloat()
        }
    }

    private fun curve(levels: FloatArray) = FloatArray(levels.size) { ln1p(levels[it] * 100.0).toFloat() }

    /** @param at [lag] refined between its neighbours. */
    private class Best(val lag: Int, val score: Double, val at: Double)

    private fun best(y: FloatArray, a: FloatArray, from: Int, to: Int, minOverlap: Int): Best? {
        val scores = Array(to - from + 1) { likeness(y, a, from + it, minOverlap) }
        val top = scores.indices.filter { scores[it] != null }.maxByOrNull { scores[it]!! } ?: return null
        val score = scores[top]!!
        val left = scores.getOrNull(top - 1)
        val right = scores.getOrNull(top + 1)
        val bend = if (left != null && right != null) left - 2 * score + right else 0.0
        val part = if (bend < 0) ((left!! - right!!) / (2 * bend)).coerceIn(-0.5, 0.5) else 0.0
        return Best(from + top, score, from + top + part)
    }

    /** Pearson's r of [y] against [a] from [lag] on, or null when too little of them overlaps. */
    private fun likeness(y: FloatArray, a: FloatArray, lag: Int, minOverlap: Int): Double? {
        val from = max(0, -lag)
        val until = min(y.size, a.size - lag)
        val n = until - from
        if (n < max(2, minOverlap)) return null
        var sy = 0.0
        var sa = 0.0
        var syy = 0.0
        var saa = 0.0
        var sya = 0.0
        for (i in from until until) {
            val p = y[i].toDouble()
            val q = a[i + lag].toDouble()
            sy += p
            sa += q
            syy += p * p
            saa += q * q
            sya += p * q
        }
        val vy = syy - sy * sy / n
        val va = saa - sa * sa / n
        return if (vy > 1e-12 && va > 1e-12) (sya - sy * sa / n) / sqrt(vy * va) else 0.0
    }
}
