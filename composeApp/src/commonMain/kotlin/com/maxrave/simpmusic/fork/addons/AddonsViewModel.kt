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
package com.maxrave.simpmusic.fork.addons

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maxrave.domain.fork.addons.AddonAgent
import com.maxrave.domain.fork.addons.AddonLimits
import com.maxrave.domain.fork.addons.AddonPause
import com.maxrave.domain.fork.addons.AddonRow
import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.domain.fork.addons.AddonSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the add field shows below itself. */
sealed interface AddingAddon {
    data object Idle : AddingAddon

    data object Working : AddingAddon

    data object Added : AddingAddon

    class Failed(val why: String) : AddingAddon
}

class AddonsViewModel(
    private val settings: AddonSettings?,
    private val playback: AddonPlayback?,
) : ViewModel() {
    /** False on a platform without addons: its settings aren't shown. */
    val offered = settings != null
    val addons: StateFlow<List<AddonRow>> = settings?.addons ?: MutableStateFlow(emptyList())

    /** Null where the device has no decoder for it, and until that is known: then there is no switch. */
    val atmos: StateFlow<Boolean?> =
        flow { if (settings?.playsAtmos() == true) emitAll(settings.atmos) }
            .flowOn(Dispatchers.Default)
            .stateIn(viewModelScope, SharingStarted.Lazily, null)

    private val _adding = MutableStateFlow<AddingAddon>(AddingAddon.Idle)
    val adding: StateFlow<AddingAddon> = _adding.asStateFlow()

    fun add(pasted: String) {
        if (_adding.value == AddingAddon.Working) return
        _adding.value = AddingAddon.Working
        change { _adding.value = add(pasted)?.let { AddingAddon.Failed(it) } ?: AddingAddon.Added }
    }

    fun forgetAdding() {
        if (_adding.value != AddingAddon.Working) _adding.value = AddingAddon.Idle
    }

    fun setOrder(ids: List<String>) = change { setOrder(ids) }

    fun setEnabled(
        id: String,
        on: Boolean,
    ) = change { setEnabled(id, on) }

    fun setQuality(
        id: String,
        quality: String?,
    ) = change { setQuality(id, quality) }

    fun setAgent(
        id: String,
        agent: AddonAgent,
    ) = change { setAgent(id, agent) }

    fun setLimits(
        id: String,
        limits: AddonLimits,
    ) = change { setLimits(id, limits) }

    fun refresh(id: String) = change { refresh(id) }

    fun remove(id: String) = change { remove(id) }

    fun pause(id: String): AddonPause? = settings?.pause(id)

    fun retry(id: String) {
        settings?.retry(id)
    }

    /** Where a song was told to come from; null when the app chooses. */
    suspend fun choice(videoId: String): String? = playback?.choice(videoId)

    fun choose(source: String?) {
        viewModelScope.launch { playback?.choose(source) }
    }

    fun upgrade() {
        viewModelScope.launch { playback?.upgrade() }
    }

    fun setAtmos(on: Boolean) = change { setAtmos(on) }

    private fun change(action: suspend AddonSettings.() -> Unit) {
        viewModelScope.launch { settings?.action() }
    }
}
