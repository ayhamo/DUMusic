/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration

/**
 * Runs only the newest request: each one waits [pause] first, and the next one cancels it, so its answer
 * can't replace a newer one. The idea is from Metrolist's search suggestions (8cc500218), GPL-3.0.
 */
class LatestRequest(
    private val scope: CoroutineScope,
    private val pause: Duration,
) {
    private var job: Job? = null

    fun start(request: suspend () -> Unit) {
        job?.cancel()
        job =
            scope.launch {
                delay(pause)
                request()
            }
    }

    fun cancel() {
        job?.cancel()
    }
}
