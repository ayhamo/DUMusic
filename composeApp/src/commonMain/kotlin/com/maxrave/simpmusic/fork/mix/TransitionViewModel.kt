/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.lifecycle.viewModelScope
import com.maxrave.domain.fork.QueueTransition
import com.maxrave.domain.fork.QueueTransitions
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.transition_limit
import simpmusic.composeapp.generated.resources.transition_preview_failed

/** The transitions between the playing song and the ones after it, one pair at a time. */
class TransitionViewModel : BaseViewModel() {
    /** [at]: seconds from the mix's start; null while it is being prepared. */
    class Preview(val at: Double?)

    private val transitions = QueueTransitions(mediaPlayerHandler)

    /** How many songs after the playing one the pair starts. */
    private val ahead = MutableStateFlow(0)
    private val playing = MutableStateFlow<Preview?>(null)
    private var job: Job? = null

    val preview: StateFlow<Preview?> = playing

    /** Null: nothing comes next. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val shown: StateFlow<QueueTransition?> =
        combine(transitions.changes, ahead) { _, ahead -> ahead }
            .mapLatest { transitions.look(it) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    fun step(by: Int) {
        stopPreview()
        ahead.value = (ahead.value + by).coerceAtLeast(0)
    }

    /** The sheet starts at the next transition again when it is opened the next time. */
    fun closed() {
        stopPreview()
        ahead.value = 0
    }

    fun change(change: TransitionChange) {
        val pair = shown.value?.pair ?: return
        stopPreview()
        viewModelScope.launch { transitions.change(pair, change) }
    }

    fun move(
        outgoing: Boolean,
        bySec: Double,
        exact: Boolean,
    ) {
        val pair = shown.value?.pair ?: return
        stopPreview()
        viewModelScope.launch {
            if (!transitions.move(pair, ahead.value, outgoing, bySec, exact)) makeToast(getString(Res.string.transition_limit))
        }
    }

    /** The app's own playback waits while the preview plays. */
    fun startPreview() {
        val pair = shown.value?.pair ?: return
        stopPreview()
        job =
            viewModelScope.launch {
                playing.value = Preview(null)
                if (!transitions.preview(pair) { if (isActive) playing.value = Preview(it) }) makeToast(getString(Res.string.transition_preview_failed))
                playing.value = null
            }
    }

    fun stopPreview() {
        job?.cancel()
        job = null
        playing.value = null
    }
}
