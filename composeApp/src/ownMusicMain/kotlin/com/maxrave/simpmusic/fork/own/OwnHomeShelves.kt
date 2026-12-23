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
            own.version.collectLatest { _shelves.value = library.shelves(own.all.value.mapNotNull { it.source }) }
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
