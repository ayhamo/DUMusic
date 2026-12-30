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

    /**
     * Waits until [mix], which is what is heard, is at [second]. The outgoing [song] plays on silently beside it and may
     * stall as it likes (a busy computer, a slow connection): nobody hears it. False when the user [stopped] or moved
     * the song, or when the mix itself stands still for [LOST_MS] while the song goes on: that one is then heard instead.
     * When the song is over by then (its player nowhere, 0) there is nothing to go back to: true, on to the next one.
     */
    suspend fun playsTo(mix: Deck, second: Double, song: Deck, stopped: () -> Boolean): Boolean {
        var last = mix.position
        var songLast = song.position
        var lost = 0L
        while (last < second) {
            if (stopped()) return false
            if (lost >= LOST_MS) return song.position == 0.0
            delay(WATCH_MS)
            val now = mix.position
            val songNow = song.position
            // both still: the whole computer is, and both go on after it
            if (now > last) lost = 0 else if (songNow > songLast || songNow == 0.0) lost += WATCH_MS
            last = now
            songLast = songNow
        }
        return true
    }

    /**
     * [playsTo], but where the user [paused] while [both] songs were heard the mix is held with the song and goes on with
     * it: given up, the next song would be gone after the pause. [gone]: the user moved the song or it was closed.
     */
    suspend fun playsOnTo(mix: Deck, second: Double, song: Deck, paused: () -> Boolean, gone: () -> Boolean, both: () -> Boolean, hold: (Boolean) -> Unit): Boolean {
        while (true) {
            val there = playsTo(mix, second, song) { paused() || gone() }
            // (paused in the very last moment: not there yet)
            if (!paused()) return there
            if (gone() || !both()) return false
            hold(true)
            while (paused() && !gone()) delay(WATCH_MS)
            if (gone()) return false
            hold(false)
        }
    }

    /**
     * Before [song] is heard again after a mix that played it up to second [heard]: moves it there if it stalled and is
     * behind, or some of it would be heard twice. Not past [end], its length, where nothing moves it any more.
     */
    fun catchUp(song: Deck, heard: Double, end: Double) {
        val at = song.position
        val to = minOf(heard, end - SEEK_SEC)
        if (at > 0 && to - at > LOST_SEC) song.seek(to)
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
     * Until [follower] is within [EXACT_SEC] of [target] (its position as the leader has it), or after [EXACT_TRIES]
     * corrections within [CLOSE_SEC], or when there is no time for another one. Returns how far off it is, or null when
     * [timeLeft] seconds ran out first.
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
        val near = if (stretched) NEAR_SEC else CLOSE_SEC
        var kept: Double? = null // near enough at the last look, and corrected since: good when no time is left for another
        while (timeLeft() > SETTLE_MS / 1000.0 + readings * EVERY_MS / 1000.0) {
            // also after a seek: another one would only make a slow song load anew
            if (!starts(follower, timeLeft)) return null
            val seen = offset(follower, target, readings)
            if (timeLeft() <= 0) return null // the leader went away during the readings
            log("%+.1f ms off, %.1f s left".format(seen * 1000, timeLeft()))
            if (abs(seen) < if (stretched) CLOSE_SEC else EXACT_SEC) return seen
            // no time for another round: near enough is better than no mix
            val last = corrections >= EXACT_TRIES || timeLeft() < MIN_NUDGE_SEC + 2 * SETTLE_MS / 1000.0 + readings * EVERY_MS / 1000.0 + SPARE_SEC
            if (abs(seen) < near) {
                if (last) return seen
                kept = seen
            } else {
                kept = null
            }
            if (stretched) expected?.let { landing = seen - it }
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
        return kept?.takeIf { timeLeft() > 0 } // else the leader is gone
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

    /**
     * Both play the same samples, so their gains add up to 1 throughout. Unless [off], the seconds [to] is beside
     * [from], is next to nothing, two copies of the song are heard until this is over: they cancel each other's highs in
     * part, a hollow sound. So it is then over in a quarter of the time.
     *
     * No faster: mpv sets the loudness once for each piece it sends, some 10 ms on Windows and 50 ms with PulseAudio,
     * and the two players' pieces begin at different moments. In between the sum is off by up to a piece's part of the
     * whole pass (recorded 2026-12-28: 6 ms at 0.4 with a pass of 80 ms).
     */
    suspend fun pass(from: Deck, to: Deck, off: Double? = null) {
        val steps = if (off != null && abs(off) < EXACT_SEC) STEPS else SHORT_STEPS
        for (i in 1..steps) {
            val x = i.toDouble() / steps
            to.gain(x)
            from.gain(1 - x)
            delay(if (steps == STEPS) STEP_MS else SHORT_STEP_MS)
        }
    }

    /**
     * [pass] to a player from one that is let go of afterwards: only once the change is heard. mpv turns down what it
     * has yet to send, so a player closed at once takes sound with it that should still be heard, and the other one is
     * not up yet: a hole of up to 95 ms (recorded 2026-12-28).
     */
    suspend fun passOn(from: Deck, to: Deck, off: Double? = null) {
        pass(from, to, off)
        delay(SENT_MS)
    }

    /** Longer than mpv and the sound system hold sound that is on its way: 0.2 s in mpv, as much again after it. */
    const val SENT_MS = 500L
    private const val SETTLE_MS = 500L
    private const val EVERY_MS = 20L
    private const val STILL_MS = 3000L
    private const val WATCH_MS = 10L
    private const val LOST_MS = 1000L

    /** For the waits of a round that take longer than asked, and for seeing that the player plays. */
    private const val SPARE_SEC = 0.5
    private const val READINGS = 25
    private const val MOVES = 5
    const val EXACT_SEC = 0.0001
    const val LOST_SEC = 0.15
    const val CLOSE_SEC = 0.002
    const val NEAR_SEC = 0.015
    private const val EXACT_TRIES = 3
    private const val SEEK_SEC = 0.5
    private const val MIN_NUDGE_SEC = 0.4
    private const val MOST_NUDGE = 0.25
    private const val STEPS = 10
    private const val STEP_MS = 24L
    private const val SHORT_STEPS = 5
    private const val SHORT_STEP_MS = 12L
}
