/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.spotify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import org.simpmusic.fork.spotifyapp.HistoryPage
import org.simpmusic.fork.spotifyapp.SpotifyHistory
import org.simpmusic.fork.spotifyapp.page

class SpotifyHistoryViewModel(
    private val history: SpotifyHistory,
) : ViewModel() {
    private val corrections = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val page: StateFlow<HistoryPage> =
        history.page(corrections).stateIn(viewModelScope, SharingStarted.Eagerly, HistoryPage(history.state.value))

    fun import(uris: List<String>) = history.import(uris)

    fun undo(importId: Long) = history.undo(importId)

    fun corrected() {
        corrections.tryEmit(Unit)
    }
}
