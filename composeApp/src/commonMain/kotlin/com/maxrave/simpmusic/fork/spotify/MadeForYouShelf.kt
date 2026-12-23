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
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.expect.ui.HorizontalScrollBar
import com.maxrave.simpmusic.extension.mouseDragScroll
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.spotifyapp.SpotifyListInfo
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyOptions
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.spotify_made_for_you

/** Asks once per visit of the app, and again when it is switched on. A failure only leaves the shelf out. */
class MadeForYouViewModel(
    options: SpotifyOptions,
    lists: SpotifyLists?,
) : ViewModel() {
    @OptIn(ExperimentalCoroutinesApi::class)
    val mixes: StateFlow<List<SpotifyListInfo>> =
        (if (lists == null) flowOf(false) else options.mixes)
            .transformLatest { on ->
                emit(emptyList())
                if (on && lists != null) (load { lists.mixes() } as? Loaded.Here)?.let { emit(it.value) }
            }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())
}

/** Home's shelf of what Spotify makes for the user. Nothing while it is off, empty or not loaded. */
@Composable
fun MadeForYouShelf(
    navController: NavController,
    side: Dp = 15.dp,
    viewModel: MadeForYouViewModel = koinViewModel(),
) {
    val mixes by viewModel.mixes.collectAsStateWithLifecycle()
    if (mixes.isEmpty()) return
    val state = rememberLazyListState()
    Column(Modifier.padding(horizontal = side)) {
        Text(
            text = stringResource(Res.string.spotify_made_for_you),
            style = typo().headlineMedium,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        )
        LazyRow(modifier = Modifier.mouseDragScroll(state), state = state) {
            items(mixes, key = { it.id }) { SpotifyCard(it, navController) }
        }
        if (getPlatform() == Platform.Desktop) HorizontalScrollBar(Modifier.fillMaxWidth().padding(horizontal = 16.dp), state)
    }
}
