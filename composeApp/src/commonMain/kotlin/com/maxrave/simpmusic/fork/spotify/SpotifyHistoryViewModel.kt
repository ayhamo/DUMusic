/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
package com.maxrave.simpmusic.fork.spotify

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.simpmusic.fork.spotifyapp.HistoryState
import org.simpmusic.fork.spotifyapp.SpotifyHistory
import org.simpmusic.fork.spotifyapp.UnmatchedSong

class SpotifyHistoryViewModel(
    private val history: SpotifyHistory,
) : ViewModel() {
    val state: StateFlow<HistoryState> = history.state
    private val _unmatched = MutableStateFlow<List<UnmatchedSong>>(emptyList())
    val unmatched: StateFlow<List<UnmatchedSong>> = _unmatched

    init {
        viewModelScope.launch {
            history.state.map { it.imports to it.songsToFind }.distinctUntilChanged().collect { load(::loadUnmatched) }
        }
        viewModelScope.launch {
            // Songs are looked up in the background, a few hundred at a time.
            while (true) {
                load(history::refresh)
                delay(5_000)
            }
        }
    }

    fun import(uris: List<String>) = history.import(uris)

    fun undo(importId: Long) = history.undo(importId)

    fun corrected() {
        viewModelScope.launch {
            load {
                history.refresh()
                loadUnmatched()
            }
        }
    }

    private suspend fun loadUnmatched() {
        _unmatched.value = history.unmatched()
    }
}
