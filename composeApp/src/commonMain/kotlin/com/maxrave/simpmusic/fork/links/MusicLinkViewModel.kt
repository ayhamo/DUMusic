/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.links

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.simpmusic.fork.spotifyapp.LinkTarget
import org.simpmusic.fork.spotifyapp.MusicLinks
import org.simpmusic.fork.spotifyapp.SpotifyTrouble
import org.simpmusic.fork.spotifyapp.readMusicLink

internal data class MusicLinkState(
    /** Null while looking, and after [trouble]. */
    val target: LinkTarget? = null,
    val trouble: SpotifyTrouble.Kind? = null,
)

class MusicLinkViewModel(
    private val destination: MusicLinkDestination,
    private val links: MusicLinks,
) : ViewModel() {
    private val _state = MutableStateFlow(MusicLinkState())
    internal val state: StateFlow<MusicLinkState> = _state
    private var opening: Job? = null

    init {
        open()
    }

    fun open() {
        opening?.cancel()
        _state.value = MusicLinkState()
        opening =
            viewModelScope.launch {
                _state.value =
                    try {
                        MusicLinkState(target = readMusicLink(destination.address)?.let { links.open(it) } ?: LinkTarget.Unsupported)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        MusicLinkState(trouble = (e as? SpotifyTrouble)?.kind ?: SpotifyTrouble.Kind.Other)
                    }
            }
    }
}
