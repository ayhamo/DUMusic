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
    private var asked = Page(limit = PAGE)
    private var askedUpTo = 0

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
                    // The same list keeps its length, so whoever scrolled far stays there.
                    val same = source?.account?.id == now.source?.account?.id && now.list in lists
                    load(Page(limit = PAGE), upTo = if (same) now.items.size else 0)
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

    private fun reload() = load(Page(limit = PAGE))

    /** Again what failed: the next part of a long list, not the list from its top. */
    fun retry() = load(asked, askedUpTo)

    fun more() {
        val now = _state.value
        if (!now.loading && now.problem == null) now.next?.let { load(it) }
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

    /** From [page] on, and further until there are [upTo] rows. */
    private fun load(
        page: Page,
        upTo: Int = 0,
    ) {
        loading?.cancel()
        asked = page
        askedUpTo = upTo
        val now = _state.value
        val source = now.source?.source ?: return _state.update { it.copy(items = emptyList(), next = null, loading = false) }
        _state.update { it.copy(loading = true, problem = null) }
        loading =
            viewModelScope.launch {
                try {
                    var found = library.list(source, now.list, now.songOrder, now.albumOrder, page)
                    var fresh = found.items
                    // A part at a time: a server may cut one big part short without saying so.
                    while (fresh.size < upTo && found.items.isNotEmpty()) {
                        val next = found.next ?: break
                        found = library.list(source, now.list, now.songOrder, now.albumOrder, next)
                        fresh = fresh + found.items
                    }
                    val end = found.next
                    _state.update {
                        // A song that a changed list gives twice would crash a list with keys.
                        val items = (if (page.offset == 0) emptyList() else it.items) + fresh
                        it.copy(items = items.distinctBy(OwnItem::key), next = end, loading = false)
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
