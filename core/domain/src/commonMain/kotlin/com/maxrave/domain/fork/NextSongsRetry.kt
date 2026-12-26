/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Asks again for the next part of a queue or playlist after a request for it failed: after 5 seconds, then after twice
 * as long each time, a minute at most. Until then [isWaiting] keeps everyone else from asking for the same part.
 */
class NextSongsRetry(
    private val scope: CoroutineScope,
) {
    private var token: String? = null
    private var pause = FIRST_PAUSE_MS
    private var waiting: Job? = null

    fun isWaiting(token: String): Boolean = token == this.token && waiting?.isActive == true

    /** The request with [token] failed. [ask] checks itself whether that part is still the next one. */
    fun onFailed(
        token: String,
        ask: () -> Unit,
    ) {
        pause = if (token == this.token) (pause * 2).coerceAtMost(LONGEST_PAUSE_MS) else FIRST_PAUSE_MS
        this.token = token
        waiting?.cancel()
        waiting =
            scope.launch {
                delay(pause)
                waiting = null
                ask()
            }
    }

    private companion object {
        const val FIRST_PAUSE_MS = 5_000L
        const val LONGEST_PAUSE_MS = 60_000L
    }
}
