/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.SearchType
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.ownmusic.OwnLibrary
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.ownmusic.few
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SourceSong
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_music

class OwnSearchViewModel(
    private val own: OwnSources,
    private val library: OwnLibrary,
) : BaseViewModel() {
    private val _hits = MutableStateFlow(SearchHits())
    val hits: StateFlow<SearchHits> = _hits.asStateFlow()
    private var asked: String? = null
    private var job: Job? = null

    fun search(query: String) {
        val text = query.trim()
        if (text == asked) return
        asked = text
        job?.cancel()
        job =
            viewModelScope.launch {
                delay(TYPING_MS)
                own.start()
                val sources = own.all.value.mapNotNull { it.source }
                if (text.isEmpty() || sources.isEmpty()) {
                    _hits.value = SearchHits()
                    return@launch
                }
                // In the order of the sources, each when it answers. The rows of the query before go with the first answer.
                val parts = arrayOfNulls<SearchHits>(sources.size)
                coroutineScope {
                    sources.forEachIndexed { index, source ->
                        launch {
                            parts[index] = library.search(listOf(source), text)
                            val found = parts.filterNotNull()
                            _hits.value = SearchHits(found.flatMap { it.songs }, found.flatMap { it.albums }, found.flatMap { it.artists })
                        }
                    }
                }
            }
    }

    fun play(song: SourceSong) = playOwn(listOf(song), 0, song.title)

    private companion object {
        const val TYPING_MS = 300L
    }
}

/** What the user's own music has for [query], of the kind the chosen filter shows. Gives whether there is any. */
@Composable
internal fun OwnSearchRows(
    query: String,
    type: SearchType,
    navController: NavController,
    modifier: Modifier = Modifier,
    viewModel: OwnSearchViewModel = koinViewModel(),
): Boolean {
    val hits by viewModel.hits.collectAsStateWithLifecycle()
    val playingId by viewModel.nowPlayingVideoId.collectAsStateWithLifecycle()
    LaunchedEffect(query) { viewModel.search(query) }
    val rows = hits.shownFor(type)
    if (rows.isEmpty()) return false
    Column(modifier) {
        SearchHeading(Res.string.own_music)
        rows.forEach { item -> OwnRow(item, playingId, navController) { if (item is OwnItem.Song) viewModel.play(item.song) } }
    }
    return true
}

/** Says where the results below it come from. */
@Composable
internal fun SearchHeading(name: StringResource) =
    Text(
        text = stringResource(name),
        style = typo().titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
    )

/** A few of each beside everything of YouTube's, all of one kind when only that is asked for. */
private fun SearchHits.shownFor(type: SearchType): List<OwnItem> =
    when (type) {
        SearchType.ALL -> few()
        SearchType.SONGS -> songs.map { OwnItem.Song(it) }
        SearchType.ALBUMS -> albums.map { OwnItem.Album(it) }
        SearchType.ARTISTS -> artists.map { OwnItem.Artist(it) }
        else -> emptyList()
    }
