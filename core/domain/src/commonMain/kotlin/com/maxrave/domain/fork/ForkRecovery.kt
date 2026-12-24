/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

/*
 * The rules here follow Metrolist's PlaybackRecoveryPolicy.kt and PlaybackFailureSkipBudget
 * (https://github.com/MetrolistGroup/Metrolist, GPL-3.0), reduced to what SimpMusic's players need.
 */

package com.maxrave.domain.fork

import kotlin.math.abs
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** How often one song is retried, and from where. One per player, used on its thread. */
class ForkRecovery(
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private var videoId: String? = null
    private var retries = 0
    private var positionMs = 0L
    private var failedAtMs = 0L
    private var earlyEnd: Pair<String, Long>? = null

    /**
     * The position to retry [videoId] from, or null to give up.
     *
     * Playing on for 30 s after a failure earns the retries back; merely starting does not, or a link
     * that dies after a few seconds would be retried for ever.
     */
    fun onFailure(
        videoId: String,
        positionMs: Long,
    ): Long? {
        val now = nowMs()
        val again = this.videoId == videoId && now - failedAtMs < FORGET_MS
        // A retry that failed before it could seek reports 0: the song still stands where it stopped.
        val resumeMs = if (again && positionMs <= 0) this.positionMs else positionMs.coerceAtLeast(0)
        if (!again || resumeMs - this.positionMs >= PROGRESS_MS) retries = 0
        this.videoId = videoId
        this.positionMs = resumeMs
        failedAtMs = now
        if (retries >= MAX_RETRIES) {
            // A play the listener asks for later starts with all its retries.
            this.videoId = null
            return null
        }
        retries++
        return resumeMs
    }

    /**
     * Whether a song that "ended" at [positionMs] was really cut off: mpv reports a link that stops
     * serving as the end of the file. Ending at the same place a second time is taken as its real end.
     */
    fun endedEarly(
        videoId: String,
        positionMs: Long,
        durationMs: Long,
    ): Boolean {
        if (durationMs <= 0 || durationMs - positionMs < EARLY_MS) return false
        val before = earlyEnd
        earlyEnd = videoId to positionMs
        return !(before != null && before.first == videoId && abs(before.second - positionMs) < SAME_PLACE_MS)
    }

    companion object {
        const val MAX_RETRIES = 4
        private const val PROGRESS_MS = 30_000L
        private const val FORGET_MS = 5 * 60_000L
        private const val EARLY_MS = 10_000L
        private const val SAME_PLACE_MS = 2_000L
    }
}

/**
 * How many songs in a row may be skipped because nothing plays them. Past that the network is the
 * likelier fault, and running through the queue would not help.
 */
class ForkSkipLimit {
    private var skips = 0
    private var song: String? = null
    private var fromMs = 0L

    fun trySkip(): Boolean {
        if (skips < MAX_SKIPS) {
            skips++
            return true
        }
        // Stopped here; the listener's next play may skip again.
        skips = 0
        return false
    }

    /** Called while playing: 30 s of one song means streams work again. */
    fun onProgress(
        videoId: String?,
        positionMs: Long,
    ) {
        if (skips == 0) return
        if (song != videoId || positionMs < fromMs) {
            song = videoId
            fromMs = positionMs
        } else if (positionMs - fromMs >= PROGRESS_MS) {
            skips = 0
        }
    }

    companion object {
        const val MAX_SKIPS = 3
        private const val PROGRESS_MS = 30_000L
    }
}

/** A failed song that waits for the connection. [shown] hears of it, so the button can say Pause: nothing else ends the wait. */
class ConnectionWait(
    private val every: Duration = 3.seconds,
    private val atMost: Duration = 10.minutes,
    /** The clock on the wall: a timer stands still while the device sleeps, and the song would start hours later. */
    private val nowMs: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val shown: (waiting: Boolean) -> Unit = {},
) {
    var active = false
        private set

    /** Asks [online] every few seconds. False when the song is no longer [wanted], or after [atMost]. */
    suspend fun until(
        wanted: () -> Boolean,
        online: suspend () -> Boolean,
    ): Boolean {
        val end = nowMs() + atMost.inWholeMilliseconds

        fun goesOn() = wanted() && nowMs() < end
        active = true
        shown(true)
        try {
            while (goesOn()) {
                delay(every)
                if (goesOn() && online()) return goesOn()
            }
            return false
        } finally {
            active = false
            shown(false)
        }
    }
}
