/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.ownmusic.kept.KeptList
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import org.simpmusic.fork.ownmusic.kept.KeptState
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.model.SourceKey

/** What the user keeps on this device, and changing it. */
class KeptViewModel(
    private val kept: KeptMusic,
    private val own: OwnSources,
) : ViewModel() {
    val state: StateFlow<KeptState> = kept.state

    init {
        viewModelScope.launch { own.start() }
    }

    /** Music that is on this device anyway has nothing to keep. */
    fun canKeep(key: SourceKey): Boolean = own.all.value.any { it.account.id == key.source && it.account.kind != SourceKind.Device }

    fun keep(list: KeptList) {
        viewModelScope.launch { kept.keep(list) }
    }

    fun remove(key: SourceKey) {
        viewModelScope.launch { kept.remove(key) }
    }

    fun removeAll() {
        viewModelScope.launch { kept.removeAll() }
    }

    fun checkNow() = kept.sync()
}
