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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString
import org.simpmusic.fork.ownmusic.OwnPlaylists
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.added_to_playlist
import simpmusic.composeapp.generated.resources.own_playlist_has_it

data class OwnPlaylistChoice(
    val playlists: List<SourcePlaylist> = emptyList(),
    val loading: Boolean = true,
    val problem: String? = null,
    val done: Boolean = false,
)

/** Puts one song into a playlist of its server, or into a new one. */
class OwnAddToPlaylistViewModel(
    private val playlists: OwnPlaylists,
    private val sources: OwnSources,
) : BaseViewModel() {
    private val _state = MutableStateFlow(OwnPlaylistChoice())
    val state: StateFlow<OwnPlaylistChoice> = _state.asStateFlow()

    fun open(song: SourceKey) {
        _state.value = OwnPlaylistChoice()
        viewModelScope.launch {
            try {
                val found = playlists.forSong(song)
                _state.update { it.copy(playlists = found, loading = false) }
            } catch (e: SourceException) {
                _state.update { it.copy(loading = false, problem = e.message) }
            }
        }
    }

    fun add(
        playlist: SourceKey,
        song: SourceKey,
    ) = change { if (playlists.add(playlist, song)) Res.string.added_to_playlist else Res.string.own_playlist_has_it }

    fun create(
        name: String,
        song: SourceKey,
    ) = change {
        playlists.create(name.trim(), song)
        sources.listsChanged()
        Res.string.added_to_playlist
    }

    /** Once: a second tap while the server still works would add the song twice. */
    private fun change(make: suspend () -> StringResource) {
        if (_state.value.loading) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            try {
                makeToast(getString(make()))
                _state.update { it.copy(done = true) }
            } catch (e: SourceException) {
                makeToast(e.message)
                _state.update { it.copy(loading = false) }
            }
        }
    }
}
