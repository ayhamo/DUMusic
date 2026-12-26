/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The pauses between tries. Trying again with growing pauses is Metrolist's idea (GPL-3.0, 21bae2d45). */
val HOME_RETRY_PAUSES = listOf(2.seconds, 5.seconds, 15.seconds, 30.seconds)

/** Runs [load] until it returns true or the pauses are used up; cancelling the coroutine ends it. */
suspend fun loadWithRetries(
    pauses: List<Duration> = HOME_RETRY_PAUSES,
    pause: suspend (Duration) -> Unit = { delay(it) },
    load: suspend (isRetry: Boolean) -> Boolean,
) {
    if (load(false)) return
    for (length in pauses) {
        pause(length)
        if (load(true)) return
    }
}
