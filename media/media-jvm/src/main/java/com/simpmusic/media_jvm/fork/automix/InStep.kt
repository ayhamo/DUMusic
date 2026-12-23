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

/** Brings a silent player in step with another, and passes the sound from one to the other where both play the same. */
internal object InStep {
    /**
     * Until [follower] is within [CLOSE_SEC] of [target] (its position as the leader has it). Returns how far off it is,
     * or null when [timeLeft] seconds ran out first.
     */
    suspend fun bring(follower: Deck, target: () -> Double, timeLeft: () -> Double, log: (String) -> Unit): Double? {
        delay(SETTLE_MS)
        while (timeLeft() > SETTLE_MS / 1000.0 + READINGS * EVERY_MS / 1000.0) {
            val off = offset(follower, target)
            log("%+.1f ms off, %.1f s left".format(off * 1000, timeLeft()))
            if (abs(off) < CLOSE_SEC) return off
            if (abs(off) > SEEK_SEC) {
                follower.seek(target() + SETTLE_MS / 10_000.0)
            } else {
                val forSec = maxOf(MIN_NUDGE_SEC, abs(off) / MOST_NUDGE)
                follower.speed(1 - off / forSec)
                delay((forSec * 1000).toLong())
                follower.speed(1.0)
            }
            delay(SETTLE_MS)
        }
        return null
    }

    /** The middle one of many readings: a single one can be some ms off. */
    suspend fun offset(follower: Deck, target: () -> Double): Double {
        val seen =
            List(READINGS) {
                delay(EVERY_MS)
                // read around the leader, so the time between the readings falls out
                val before = follower.position
                val t = target()
                (before + follower.position) / 2 - t
            }
        return seen.sorted()[READINGS / 2]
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
    private const val READINGS = 25
    const val CLOSE_SEC = 0.002
    private const val SEEK_SEC = 0.5
    private const val MIN_NUDGE_SEC = 0.4
    private const val MOST_NUDGE = 0.25
    private const val STEPS = 10
    private const val STEP_MS = 8L
}
