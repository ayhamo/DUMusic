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
package org.simpmusic.fork.spotify.http

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.simpmusic.fork.spotify.Time

/** Spaces the requests to one Spotify service and keeps quiet for as long as Spotify asked. */
internal class RequestPacer(private val time: Time) {
    private val turn = Mutex()
    private var lastAt = 0L

    @Volatile private var quietUntil = 0L

    @Volatile private var dailyQuota = false

    fun quiet(untilMs: Long, quota: Boolean) {
        if (untilMs <= quietUntil) return
        quietUntil = untilMs
        dailyQuota = quota
    }

    /** Returns when a request may be sent. A long break is an exception, so nobody waits for hours. */
    suspend fun awaitTurn() = turn.withLock {
        val quiet = quietUntil - time.now()
        if (quiet > LONGEST_WAIT_MS) throw SpotifyException.RateLimited(quietUntil, dailyQuota)
        val wait = maxOf(quiet, lastAt + GAP_MS - time.now())
        if (wait > 0) time.pause(wait)
        lastAt = time.now()
    }

    companion object {
        const val GAP_MS = 350L
        const val LONGEST_WAIT_MS = 15_000L
    }
}
