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
import com.maxrave.simpmusic.expect.openUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.simpmusic.fork.spotifyapp.PlaylistsToSync
import org.simpmusic.fork.spotifyapp.SpotifySync
import org.simpmusic.fork.spotifyapp.SyncChoice
import org.simpmusic.fork.spotifyapp.SyncForecast
import org.simpmusic.fork.spotifyapp.SyncState

class SpotifySyncViewModel(
    private val sync: SpotifySync,
) : ViewModel() {
    val state: StateFlow<SyncState> = sync.state
    val redirectAddress: String = sync.redirectAddress

    /** What the user has set on the screen, not saved yet. */
    private val _draft = MutableStateFlow(SyncChoice())
    val draft: StateFlow<SyncChoice> = _draft

    /** Null until the user wants to choose single playlists. */
    private val _playlists = MutableStateFlow<Loaded<PlaylistsToSync>?>(null)
    internal val playlists: StateFlow<Loaded<PlaylistsToSync>?> = _playlists

    /** What [draft] would do; null until asked for. */
    private val _forecast = MutableStateFlow<Loaded<SyncForecast>?>(null)
    internal val forecast: StateFlow<Loaded<SyncForecast>?> = _forecast
    private var forecasting: Job? = null

    init {
        viewModelScope.launch {
            load(sync::refresh)
            _draft.value = sync.state.value.choice
        }
    }

    fun isClientId(text: String) = sync.isClientId(text)

    fun connect(
        clientId: String,
        page: String,
    ) = sync.connect(clientId, page, ::openUrl)

    fun stopConnecting() = sync.stopConnecting()

    fun disconnect() {
        change { SyncChoice() }
        sync.disconnect()
    }

    /** Another choice needs another preview. */
    fun change(edit: (SyncChoice) -> SyncChoice) {
        _draft.update(edit)
        forecasting?.cancel()
        _forecast.value = null
    }

    fun loadPlaylists() {
        _playlists.value = Loaded.Loading
        viewModelScope.launch { _playlists.value = load(sync::playlists) }
    }

    fun preview() {
        forecasting?.cancel()
        _forecast.value = Loaded.Loading
        forecasting = viewModelScope.launch { _forecast.value = load { sync.preview(_draft.value) } }
    }

    fun turnOn() {
        viewModelScope.launch {
            load { sync.turnOn(_draft.value) }
            _forecast.value = null
        }
    }

    fun turnOff() {
        change { SyncChoice() }
        sync.turnOff()
    }

    fun syncNow() = sync.syncNow()

    fun allowRemovals(listId: String) = sync.allowRemovals(listId)

    fun startOver() = sync.startOver()
}
