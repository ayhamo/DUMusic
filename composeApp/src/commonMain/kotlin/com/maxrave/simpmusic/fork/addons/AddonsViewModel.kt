package com.maxrave.simpmusic.fork.addons

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.maxrave.domain.fork.addons.AddonAgent
import com.maxrave.domain.fork.addons.AddonLimits
import com.maxrave.domain.fork.addons.AddonPause
import com.maxrave.domain.fork.addons.AddonRow
import com.maxrave.domain.fork.addons.AddonSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
) : ViewModel() {
    /** False on a platform without addons: its settings aren't shown. */
    val offered = settings != null
    val addons: StateFlow<List<AddonRow>> = settings?.addons ?: MutableStateFlow(emptyList())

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

    private fun change(action: suspend AddonSettings.() -> Unit) {
        viewModelScope.launch { settings?.action() }
    }
}
