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
