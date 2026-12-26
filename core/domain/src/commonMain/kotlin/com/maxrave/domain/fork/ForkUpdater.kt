/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.flow.StateFlow

/** Our updates. Only the portable PC app has one, and only once the build knows where our releases are. */
interface ForkUpdater {
    val state: StateFlow<ForkUpdateState>

    /** Looks for a newer version and downloads it. It is put in place at the next start. */
    fun check()
}

sealed interface ForkUpdateState {
    data object Idle : ForkUpdateState

    data object Checking : ForkUpdateState

    data object Newest : ForkUpdateState

    data class Downloading(
        val version: String,
        val percent: Int,
    ) : ForkUpdateState

    data class Ready(
        val version: String,
    ) : ForkUpdateState

    data object Failed : ForkUpdateState
}
