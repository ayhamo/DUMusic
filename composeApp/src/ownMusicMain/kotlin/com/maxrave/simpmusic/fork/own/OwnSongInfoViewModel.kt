/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.lifecycle.viewModelScope
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.OwnSongInfo
import org.simpmusic.fork.ownmusic.info
import org.simpmusic.fork.ownmusic.rate
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.model.SourceKey

/** What the source says of one song right now, and its rating. */
class OwnSongInfoViewModel(
    private val sources: Sources,
) : BaseViewModel() {
    private val _state = MutableStateFlow(OwnSongInfo())
    val state: StateFlow<OwnSongInfo> = _state.asStateFlow()
    private var job: Job? = null

    fun open(key: SourceKey) {
        _state.value = OwnSongInfo()
        job?.cancel()
        job =
            viewModelScope.launch {
                try {
                    _state.value = sources.info(key)
                } catch (e: SourceException) {
                    _state.update { it.copy(problem = e.message) }
                }
            }
    }

    /** Shown at once and taken back when the source doesn't take it. The star it already has takes the rating away. */
    fun rate(stars: Int) {
        val song = _state.value.song ?: return
        val new = if (song.rating == stars) 0 else stars
        show(song.key, new)
        viewModelScope.launch {
            try {
                sources.rate(song.key, new)
            } catch (e: SourceException) {
                show(song.key, song.rating)
                makeToast(e.message)
            }
        }
    }

    private fun show(
        key: SourceKey,
        stars: Int?,
    ) = _state.update { now ->
        val song = now.song?.takeIf { it.key == key } ?: return@update now
        now.copy(song = song.copy(rating = stars))
    }
}
