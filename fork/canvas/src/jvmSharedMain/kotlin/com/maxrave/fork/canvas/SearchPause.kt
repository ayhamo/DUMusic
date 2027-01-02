/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import java.io.IOException

/**
 * Stops the searches the app makes by itself after YouTube refused one: 2 minutes, twice as long each time it refuses
 * again, at most 16. A good answer ends it. What a person searches for is always sent.
 */
internal class SearchPause(
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    private var untilMs: Long? = null
    private var nextMs = FIRST_MS

    fun <T> byItself(search: () -> T): T {
        if (paused()) throw IOException("YouTube refused a search, so none is sent for now")
        return byPerson(search)
    }

    fun <T> byPerson(search: () -> T): T {
        val answer =
            try {
                search()
            } catch (e: HttpFailure) {
                if (e.code in REFUSALS) refused()
                throw e
            }
        good()
        return answer
    }

    @Synchronized
    private fun paused() = untilMs?.let { nowMs() < it } == true

    // A person who tries again during a pause doesn't make it longer.
    @Synchronized
    private fun refused() {
        if (paused()) return
        untilMs = nowMs() + nextMs
        nextMs = minOf(nextMs * 2, LONGEST_MS)
    }

    @Synchronized
    private fun good() {
        untilMs = null
        nextMs = FIRST_MS
    }

    private companion object {
        val REFUSALS = setOf(403, 429)
        const val FIRST_MS = 2 * 60_000L
        const val LONGEST_MS = 16 * 60_000L
    }
}
