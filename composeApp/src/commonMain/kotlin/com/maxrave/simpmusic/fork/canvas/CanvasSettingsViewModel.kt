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
package com.maxrave.simpmusic.fork.canvas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maxrave.fork.canvas.CanvasSource
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class CanvasSettingsViewModel(
    private val settings: CanvasSettings,
    private val canvas: SongCanvas,
) : ViewModel() {
    val makesLoops = canvas.makesLoops
    val musicVideo: StateFlow<Boolean> = settings.musicVideo.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val bestPart: StateFlow<Boolean> = settings.bestPart.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val sources: StateFlow<Set<CanvasSource>> = settings.sources.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val order: StateFlow<List<CanvasSource>> = settings.order.stateIn(viewModelScope, SharingStarted.Eagerly, CanvasSource.DEFAULT_ORDER)
    val limitMb: StateFlow<Int?> = settings.limitMb.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _loopsSize = MutableStateFlow(0L)
    val loopsSize: StateFlow<Long> = _loopsSize.asStateFlow()

    init {
        viewModelScope.launch { _loopsSize.value = canvas.loopsSize() }
    }

    fun setMusicVideo(on: Boolean) {
        viewModelScope.launch { settings.setMusicVideo(on) }
    }

    fun setBestPart(on: Boolean) {
        viewModelScope.launch { settings.setBestPart(on) }
    }

    fun setOrder(order: List<CanvasSource>) {
        viewModelScope.launch { settings.setOrder(order) }
    }

    fun setLimitMb(megabytes: Int) {
        viewModelScope.launch {
            settings.setLimitMb(megabytes)
            canvas.trimCaches()
            _loopsSize.value = canvas.loopsSize()
        }
    }

    fun clearLoops() {
        viewModelScope.launch {
            canvas.clearLoops()
            _loopsSize.value = canvas.loopsSize()
        }
    }
}
