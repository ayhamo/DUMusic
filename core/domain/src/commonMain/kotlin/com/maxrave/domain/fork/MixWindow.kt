/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.mediaservice.handler.ControlState
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Whether the window of our mix has ended. The player still crossfades then, until the next song's own player has taken
 * over; that is not shown. SimpMusic's own crossfade has no such window.
 */
object MixWindow {
    private val over = MutableStateFlow(false)

    /** Stays true until the next mix or crossfade: the player's own state follows a moment later. */
    val isOver: StateFlow<Boolean> = over.asStateFlow()

    /** The player begins a mix or a crossfade. */
    fun begins() {
        over.value = false
    }

    /** What is heard has passed the end of the mix's window. */
    fun ends() {
        over.value = true
    }
}

/** The player's state as the app shows it: no crossfade once the mix's window has ended. */
val MediaPlayerHandler.shownState: Flow<ControlState>
    get() = combine(controlState, MixWindow.isOver) { state, over -> if (over && state.isCrossfading) state.copy(isCrossfading = false) else state }.distinctUntilChanged()
