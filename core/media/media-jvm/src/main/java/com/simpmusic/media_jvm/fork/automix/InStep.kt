/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import kotlin.math.abs
import kotlinx.coroutines.delay

/** A playing song as far as getting two of them in step needs it. */
internal interface Deck {
    /** The song second heard now; 0 when nothing is. */
    val position: Double

    /** 1 is the song's own speed. */
    fun speed(x: Double)

    fun seek(second: Double)

    /** Loudness from 0 to 1, on top of the user's volume. */
    fun gain(x: Double)
}

/** How much of the mix is left for the hand-over, on the mix's clock: from [settled] to [end] at [pace]. */
internal class TimeLeft(private val settled: Double, private val end: Double, private val pace: Double, private val position: () -> Double) {
    private var last = 0.0

    /** Seconds until the last one. 0 also while the mix is nowhere: it has ended, or stands still. */
    fun left(): Double {
        val at = position()
        if (at > 0) last = at
        return if (at < settled) 0.0 else (end - at) / pace - 1
    }

    /** It was heard up to its last second, rather than stopped on the way. */
    val atEnd: Boolean get() = last >= end - pace
}

/** Brings a silent player in step with another, and passes the sound from one to the other where both play the same. */
internal object InStep {
    /** Waits until [deck] is at [second]. False when it stands still on the way, unless that is because it is [paused]. */
    suspend fun reach(deck: Deck, second: Double, paused: () -> Boolean): Boolean {
        var last = deck.position
        var still = 0L
        while (last < second) {
            if (still >= STILL_MS) return false
            delay(EVERY_MS)
            val now = deck.position
            still = if (now > last || paused()) 0L else still + EVERY_MS
            last = now
        }
        return true
    }

    /** Waits until [deck] plays: a song that still loads stands still. False when [timeLeft] seconds ran out first. */
    suspend fun starts(deck: Deck, timeLeft: () -> Double): Boolean {
        var last = deck.position
        var moved = 0
        while (moved < MOVES) {
            if (timeLeft() <= 0) return false
            delay(EVERY_MS)
            val now = deck.position
            if (now > last) moved++ else if (now < last) moved = 0
            last = now
        }
        return true
    }

    /**
     * Until [follower] is within [CLOSE_SEC] of [target] (its position as the leader has it). Returns how far off it is,
     * or null when [timeLeft] seconds ran out first.
     *
     * [stretched]: one of the two plays at another speed than x1 with its pitch kept. mpv then plays in pieces, some ms
     * early or late, and starts anew after each correction, always about as far off. So that is learned and corrected
     * along, and after [EXACT_TRIES] corrections [NEAR_SEC] will do.
     */
    suspend fun bring(follower: Deck, target: () -> Double, timeLeft: () -> Double, stretched: Boolean = false, log: (String) -> Unit): Double? {
        delay(SETTLE_MS)
        val readings = if (stretched) 2 * READINGS else READINGS
        var corrections = 0
        var expected: Double? = null
        var landing = 0.0
        while (timeLeft() > SETTLE_MS / 1000.0 + readings * EVERY_MS / 1000.0) {
            // also after a seek: another one would only make a slow song load anew
            if (!starts(follower, timeLeft)) return null
            val seen = offset(follower, target, readings)
            if (timeLeft() <= 0) return null // the leader went away during the readings
            log("%+.1f ms off, %.1f s left".format(seen * 1000, timeLeft()))
            if (abs(seen) < CLOSE_SEC) return seen
            if (stretched) {
                // no time for another round: near enough is better than no mix
                val last = corrections >= EXACT_TRIES || timeLeft() < MIN_NUDGE_SEC + 2 * SETTLE_MS / 1000.0 + readings * EVERY_MS / 1000.0
                if (last && abs(seen) < NEAR_SEC) return seen
                expected?.let { landing = seen - it }
            }
            val off = seen + landing
            expected = null
            if (abs(off) > SEEK_SEC) {
                follower.seek(target() + SETTLE_MS / 10_000.0)
            } else {
                val forSec = maxOf(MIN_NUDGE_SEC, abs(off) / MOST_NUDGE)
                if (forSec > timeLeft()) return null
                try {
                    follower.speed(1 - off / forSec)
                    delay((forSec * 1000).toLong())
                } finally {
                    follower.speed(1.0) // also when cancelled: the user may be about to hear it
                }
                corrections++
                expected = -landing
            }
            delay(SETTLE_MS)
        }
        return null
    }

    /** The middle one of many readings: a single one can be some ms off. */
    suspend fun offset(follower: Deck, target: () -> Double, readings: Int = READINGS): Double {
        val seen =
            List(readings) {
                delay(EVERY_MS)
                // read around the leader, so the time between the readings falls out
                val before = follower.position
                val t = target()
                (before + follower.position) / 2 - t
            }
        return seen.sorted()[readings / 2]
    }

    /** Both play the same samples, so their gains add up to 1 throughout. */
    suspend fun pass(from: Deck, to: Deck) {
        for (i in 1..STEPS) {
            val x = i.toDouble() / STEPS
            to.gain(x)
            from.gain(1 - x)
            delay(STEP_MS)
        }
    }

    private const val SETTLE_MS = 500L
    private const val EVERY_MS = 20L
    private const val STILL_MS = 3000L
    private const val READINGS = 25
    private const val MOVES = 5
    const val CLOSE_SEC = 0.002
    const val NEAR_SEC = 0.015
    private const val EXACT_TRIES = 3
    private const val SEEK_SEC = 0.5
    private const val MIN_NUDGE_SEC = 0.4
    private const val MOST_NUDGE = 0.25
    private const val STEPS = 10
    private const val STEP_MS = 8L
}
