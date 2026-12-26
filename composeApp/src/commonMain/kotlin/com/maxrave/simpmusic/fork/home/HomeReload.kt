/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.home

import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Whose Home it is: the signed-in account, and the chip above the shelves ([chip] is null for none). */
internal data class HomeFeed(
    val account: HomeAccount,
    val chip: String?,
)

/** One Google sign-in holds several accounts; [pageId] and [authUser] tell them apart. */
internal data class HomeAccount(
    val cookie: String,
    val pageId: String,
    val authUser: Int,
) {
    override fun toString() = "HomeAccount" // the cookie stays out of logs
}

/** The pauses between tries. Trying again with growing pauses is Metrolist's idea (GPL-3.0, 21bae2d45). */
internal val HOME_RETRY_PAUSES = listOf(2.seconds, 5.seconds, 15.seconds, 30.seconds)

/** Runs [load] until it returns true or the pauses are used up; cancelling the coroutine ends it. */
internal suspend fun loadWithRetries(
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
