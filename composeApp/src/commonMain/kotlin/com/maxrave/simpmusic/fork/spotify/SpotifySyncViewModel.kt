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
import com.maxrave.simpmusic.expect.openUrl
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.simpmusic.fork.spotifyapp.ListOutcome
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
    private var listing: Job? = null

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
        thanks: String,
    ) = sync.connect(clientId, thanks, ::openUrl)

    fun stopConnecting() = sync.stopConnecting()

    fun disconnect() {
        // They are the account's, and the next one has others.
        listing?.cancel()
        _playlists.value = null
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
        if (listing?.isActive == true) return
        _playlists.value = Loaded.Loading
        listing = viewModelScope.launch { _playlists.value = load(sync::playlists) }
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

    fun allowRemovals(list: ListOutcome) = sync.allowRemovals(list)

    fun startOver() = sync.startOver()
}
