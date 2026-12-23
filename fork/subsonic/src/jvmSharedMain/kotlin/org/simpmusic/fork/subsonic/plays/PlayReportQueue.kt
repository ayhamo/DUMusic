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
package org.simpmusic.fork.subsonic.plays

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.simpmusic.fork.subsonic.error.SubsonicException

/**
 * Finished plays on their way to the server: kept first, then sent one at a time, oldest first.
 *
 * [add] works offline. Call [flush] after it, when the network comes back and when the app starts.
 * One store belongs to one queue at a time.
 */
class PlayReportQueue(private val store: PlayReportStore, private val target: PlayReportTarget) {
    private val storing = Mutex()
    private val flushing = Mutex()
    private val done = ArrayDeque<String>()

    /** Keeps a play. The same play added again, waiting or just sent, is ignored. */
    suspend fun add(songId: String, startedAtMs: Long) = change { plays ->
        val play = PlayReport(target.account, songId, startedAtMs)
        if (play.key in done || plays.any { it.key == play.key }) plays else (plays + play).takeLast(MAX_WAITING)
    }

    suspend fun waiting(): Int = storing.withLock { store.load() }.count { it.account == target.account }

    /** Sends what is waiting for this account. Stops at the first failure that isn't about the play itself, and keeps the rest. */
    suspend fun flush(): FlushResult = flushing.withLock { sendAll() }

    private suspend fun sendAll(): FlushResult {
        var sent = 0
        while (true) {
            val play = next() ?: return FlushResult(sent, stoppedBy = null)
            try {
                if (!play.tried || !target.hasCounted(play)) target.report(play)
                finish(play)
                sent++
            } catch (e: SubsonicException) {
                if (!givenUp(play, e)) return FlushResult(sent, stoppedBy = e)
            }
        }
    }

    /** The oldest play as it was, now marked as tried: the app may be closed before the answer comes. */
    private suspend fun next(): PlayReport? {
        var next: PlayReport? = null
        change { plays ->
            next = plays.firstOrNull { it.account == target.account }
            plays.map { if (it.key == next?.key) it.copy(tried = true) else it }
        }
        return next
    }

    private suspend fun finish(play: PlayReport) = change { plays ->
        done.addLast(play.key)
        if (done.size > REMEMBERED) done.removeFirst()
        plays.filterNot { it.key == play.key }
    }

    /** Drops [play] when its song is gone, or when the server keeps refusing it and it would hold up all others. */
    private suspend fun givenUp(play: PlayReport, error: SubsonicException): Boolean {
        val refusals = play.refusals + if (error is SubsonicException.Refused) 1 else 0
        if (error is SubsonicException.NotFound || refusals >= MAX_REFUSALS) {
            finish(play)
            return true
        }
        change { plays -> plays.map { if (it.key == play.key) it.copy(refusals = refusals) else it } }
        return false
    }

    private suspend fun change(edit: (List<PlayReport>) -> List<PlayReport>) = storing.withLock {
        val before = store.load()
        val after = edit(before)
        if (after != before) store.save(after)
    }

    private companion object {
        /** About ten days of music without a break. The oldest go first. */
        const val MAX_WAITING = 5_000
        const val MAX_REFUSALS = 5
        const val REMEMBERED = 100
    }
}

/** How many plays were sent, and what stopped the rest; null when none are left. */
data class FlushResult(val sent: Int, val stoppedBy: SubsonicException?)
