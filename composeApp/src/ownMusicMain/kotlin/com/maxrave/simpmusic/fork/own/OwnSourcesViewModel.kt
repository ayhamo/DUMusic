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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.ownmusic.SourceState

/** The sources in Settings, and what can be done with one that is there. */
class OwnSourcesViewModel(
    private val own: OwnSources,
) : ViewModel() {
    val sources: StateFlow<List<SourceState>> = own.all

    private val _answers = MutableStateFlow<String?>(null)

    /** The source that just answered a check. */
    val answers: StateFlow<String?> = _answers.asStateFlow()

    init {
        viewModelScope.launch { own.start() }
    }

    fun check(id: String) {
        _answers.value = null
        viewModelScope.launch { if (own.check(id)) _answers.value = id }
    }

    fun lookAgain(id: String) = own.scan(id)

    fun remove(id: String) {
        viewModelScope.launch { own.remove(id) }
    }
}
