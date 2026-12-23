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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.ownmusic.OwnLibrary
import org.simpmusic.fork.ownmusic.OwnList
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.ownmusic.SourceState
import org.simpmusic.fork.ownmusic.lists
import org.simpmusic.fork.ownmusic.toTrack
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SongOrder

data class OwnLibraryState(
    val sources: List<SourceState> = emptyList(),
    val source: SourceState? = null,
    val lists: List<OwnList> = emptyList(),
    val list: OwnList = OwnList.Songs,
    val songOrder: SongOrder? = null,
    val albumOrder: AlbumOrder? = null,
    val items: List<OwnItem> = emptyList(),
    val next: Page? = null,
    val loading: Boolean = true,
    val problem: String? = null,
)

/** The library of one source at a time, a list at a time. */
class OwnLibraryViewModel(
    private val own: OwnSources,
    private val library: OwnLibrary,
) : BaseViewModel() {
    private val _state = MutableStateFlow(OwnLibraryState())
    val state: StateFlow<OwnLibraryState> = _state.asStateFlow()
    private var loading: Job? = null

    init {
        viewModelScope.launch { own.start() }
        viewModelScope.launch {
            var shown: Int? = null
            combine(own.all, own.version, ::Pair).collect { (sources, version) ->
                val now = _state.value
                val source = sources.find { it.account.id == now.source?.account?.id } ?: sources.firstOrNull()
                val lists = source?.source?.lists.orEmpty()
                _state.update { it.copy(sources = sources, source = source, lists = lists, list = it.list.takeIf(lists::contains) ?: OwnList.Songs) }
                // What a scan counts up changes the sources too, but not what is on the list.
                if (shown != version) {
                    shown = version
                    reload()
                }
            }
        }
    }

    fun chooseSource(id: String) {
        _state.update { old ->
            val source = old.sources.find { it.account.id == id }
            val lists = source?.source?.lists.orEmpty()
            old.copy(source = source, lists = lists, list = old.list.takeIf(lists::contains) ?: OwnList.Songs, songOrder = null, albumOrder = null, items = emptyList())
        }
        reload()
    }

    fun chooseList(list: OwnList) {
        _state.update { it.copy(list = list, items = emptyList()) }
        reload()
    }

    fun sortSongs(order: SongOrder) {
        _state.update { it.copy(songOrder = order, items = emptyList()) }
        reload()
    }

    fun sortAlbums(order: AlbumOrder) {
        _state.update { it.copy(albumOrder = order, items = emptyList()) }
        reload()
    }

    fun reload() = load(Page(limit = PAGE))

    fun more() {
        val now = _state.value
        if (!now.loading && now.problem == null) now.next?.let(::load)
    }

    fun play(item: OwnItem.Song) {
        val songs = _state.value.items.filterIsInstance<OwnItem.Song>().map { it.song }
        playOwn(songs, songs.indexOf(item.song), _state.value.source?.account?.name.orEmpty())
    }

    /** Next goes to the next station. */
    fun play(item: OwnItem.Station) {
        val name = _state.value.source?.account?.name.orEmpty()
        val stations = _state.value.items.filterIsInstance<OwnItem.Station>()
        playOwnTracks(stations.map { it.station.toTrack(name) }, stations.indexOf(item), name)
    }

    private fun load(page: Page) {
        loading?.cancel()
        val now = _state.value
        val source = now.source?.source ?: return _state.update { it.copy(items = emptyList(), next = null, loading = false) }
        _state.update { it.copy(loading = true, problem = null) }
        loading =
            viewModelScope.launch {
                try {
                    val found = library.list(source, now.list, now.songOrder, now.albumOrder, page)
                    _state.update {
                        // A song that a changed list gives twice would crash a list with keys.
                        val items = (if (page.offset == 0) emptyList() else it.items) + found.items
                        it.copy(items = items.distinctBy(OwnItem::key), next = found.next, loading = false)
                    }
                } catch (e: SourceException) {
                    _state.update { it.copy(loading = false, problem = e.message) }
                }
            }
    }

    private companion object {
        const val PAGE = 100
    }
}
