/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
