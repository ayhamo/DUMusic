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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.maxrave.simpmusic.extension.mouseDragScroll
import com.maxrave.simpmusic.ui.component.HomeItemContentPlaylist
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.ownmusic.OwnLibrary
import org.simpmusic.fork.ownmusic.OwnShelf
import org.simpmusic.fork.ownmusic.OwnSources

class OwnHomeViewModel(
    private val own: OwnSources,
    private val library: OwnLibrary,
) : ViewModel() {
    private val _shelves = MutableStateFlow<List<OwnShelf>>(emptyList())
    val shelves: StateFlow<List<OwnShelf>> = _shelves.asStateFlow()

    init {
        viewModelScope.launch {
            own.start()
            // Only used on the main thread. Kept between rounds, so a reload doesn't blank a source that is still asked.
            val bySource = HashMap<String, List<OwnShelf>>()
            own.version.collectLatest {
                val sources = own.all.value.mapNotNull { it.source }
                bySource.keys.retainAll(sources.mapTo(HashSet()) { it.info.id })
                _shelves.value = sources.flatMap { bySource[it.info.id].orEmpty() }
                // Each source shows when it answers: one that is out of reach doesn't hold back the others.
                coroutineScope {
                    sources.forEach { source ->
                        launch {
                            bySource[source.info.id] = library.shelves(listOf(source))
                            _shelves.value = sources.flatMap { bySource[it.info.id].orEmpty() }
                        }
                    }
                }
            }
        }
    }
}

/** What is new and what is played most in one source, as rows on Home. */
@Composable
internal fun OwnHomeRows(
    source: String,
    navController: NavController,
    viewModel: OwnHomeViewModel = koinViewModel(),
) {
    val shelves by viewModel.shelves.collectAsStateWithLifecycle()
    Column {
        shelves.filter { it.albums.first().key.source == source }.forEach { shelf ->
            val state = rememberLazyListState()
            Text(text = shelf.source, style = typo().bodyMedium, modifier = Modifier.padding(top = 8.dp))
            Text(
                text = stringResource(shelf.order.label()),
                style = typo().headlineMedium,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(bottom = 5.dp),
            )
            LazyRow(state = state, modifier = Modifier.mouseDragScroll(state)) {
                items(shelf.albums, key = { it.key.toString() }) { album ->
                    HomeItemContentPlaylist(
                        onClick = { navController.navigate(OwnPageDestination(album.key.toString())) },
                        data = album.toCard(),
                    )
                }
            }
        }
    }
}
