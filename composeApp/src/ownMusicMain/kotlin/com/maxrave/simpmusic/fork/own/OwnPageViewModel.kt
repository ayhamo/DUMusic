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
import org.jetbrains.compose.resources.getString
import org.simpmusic.fork.ownmusic.OwnLibrary
import org.simpmusic.fork.ownmusic.OwnPage
import org.simpmusic.fork.ownmusic.OwnPlaylists
import org.simpmusic.fork.ownmusic.OwnMixes
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_no_radio

data class OwnPageState(
    val page: OwnPage? = null,
    val loading: Boolean = true,
    val problem: String? = null,
    val hasRadio: Boolean = false,
    /** The page then has all its songs. */
    val ordering: Boolean = false,
    val deleted: Boolean = false,
)

/** One album, artist, playlist or genre. */
class OwnPageViewModel(
    private val library: OwnLibrary,
    private val mixes: OwnMixes,
    private val playlists: OwnPlaylists,
    private val sources: OwnSources,
) : BaseViewModel() {
    private val _state = MutableStateFlow(OwnPageState())
    val state: StateFlow<OwnPageState> = _state.asStateFlow()
    private var job: Job? = null

    fun open(key: String) {
        val parsed = SourceKey.parse(key)
        if (parsed == null || _state.value.page?.key == parsed) return
        work { library.page(parsed) }
        viewModelScope.launch {
            // For an album or a list its songs are what one wants to hear; its radio is one of their menus away.
            val hasRadio = parsed.kind == ItemKind.Artist && mixes.canStart(parsed)
            _state.update { it.copy(hasRadio = hasRadio) }
        }
    }

    fun retry(key: String) = if (_state.value.page == null) open(key) else more()

    fun more() {
        val now = _state.value
        if (!now.loading && now.page?.next != null) work { page -> page?.let { library.more(it) } }
    }

    fun play(index: Int) {
        val page = _state.value.page ?: return
        playOwn(page.songs, index, page.title, page.key)
    }

    /** All of it, also what the page hasn't loaded yet. */
    fun playAll(shuffled: Boolean) {
        val page = _state.value.page ?: return
        if (_state.value.loading) return
        work { now ->
            val songs = library.everySong(page)
            playOwn(if (shuffled) songs.shuffled() else songs, 0, page.title, page.key.takeUnless { shuffled })
            now
        }
    }

    /** The artist and what goes with them. */
    fun startRadio() {
        val page = _state.value.page ?: return
        if (_state.value.loading) return
        work { now ->
            val part = mixes.start(page.key)
            if (part == null) makeToast(getString(Res.string.own_no_radio)) else playRadio(part, page.title)
            now
        }
    }

    /** [page] is what was on the screen: its [index] means nothing in a list that changed since. */
    fun remove(
        page: OwnPage,
        index: Int,
    ) = change { now ->
        if (now !== page) return@change now
        playlists.remove(page, index)
        page.copy(songs = page.songs.filterIndexed { i, _ -> i != index }, next = page.next?.let { it.copy(offset = it.offset - 1) })
    }

    fun startOrdering() = change { page ->
        val songs = playlists.songs(page.key)
        _state.update { it.copy(ordering = true) }
        page.copy(songs = songs, next = null)
    }

    fun stopOrdering() = _state.update { it.copy(ordering = false) }

    fun order(songs: List<SourceSong>) = change { page ->
        playlists.reorder(page.key, page.songs.map { it.key }, songs.map { it.key })
        page.copy(songs = songs)
    }

    fun delete() = change { page ->
        playlists.delete(page.key)
        sources.listsChanged()
        _state.update { it.copy(deleted = true) }
        page
    }

    /** One change of the playlist at a time. What goes wrong is said at once, as the end of the page may be far away. */
    private fun change(make: suspend (OwnPage) -> OwnPage) {
        val page = _state.value.page ?: return
        if (_state.value.loading) return
        work {
            try {
                make(page)
            } catch (e: SourceException) {
                makeToast(e.message)
                if (e.problem == Problem.Changed) library.page(page.key) else page
            }
        }
    }

    private fun work(change: suspend (OwnPage?) -> OwnPage?) {
        job?.cancel()
        _state.update { it.copy(loading = true, problem = null) }
        job =
            viewModelScope.launch {
                try {
                    val page = change(_state.value.page)
                    _state.update { it.copy(page = page, loading = false) }
                } catch (e: SourceException) {
                    _state.update { it.copy(loading = false, problem = e.message) }
                }
            }
    }
}
