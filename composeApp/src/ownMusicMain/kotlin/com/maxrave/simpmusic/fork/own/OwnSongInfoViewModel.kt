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

import androidx.lifecycle.viewModelScope
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

data class OwnSongInfo(
    val song: SourceSong? = null,
    val source: String = "",
    val canRate: Boolean = false,
    val problem: String? = null,
)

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
                    val source = sources.of(key) ?: throw SourceException(Problem.Login, SOURCE_GONE)
                    _state.value = OwnSongInfo(source.song(key), source.info.name, canRate = source.ratings != null)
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
                sources.of(song.key)?.ratings?.set(song.key, new) ?: throw SourceException(Problem.Login, SOURCE_GONE)
            } catch (e: SourceException) {
                show(song.key, song.rating)
                makeToast(e.message)
            }
        }
    }

    private fun show(
        key: SourceKey,
        stars: Int?,
    ) = _state.update { now -> if (now.song?.key == key) now.copy(song = now.song.copy(rating = stars)) else now }

    private companion object {
        const val SOURCE_GONE = "This source was removed, or needs you to sign in again"
    }
}
