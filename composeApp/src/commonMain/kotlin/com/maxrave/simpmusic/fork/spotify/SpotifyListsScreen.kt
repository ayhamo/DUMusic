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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavController
import com.maxrave.domain.data.entities.LocalPlaylistEntity
import com.maxrave.domain.data.model.searchResult.playlists.PlaylistsResult
import com.maxrave.domain.data.model.searchResult.songs.Thumbnail
import com.maxrave.domain.data.type.HomeContentType
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.PlatformBackdrop
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.Chip
import com.maxrave.simpmusic.ui.component.EndOfPage
import com.maxrave.simpmusic.ui.component.HomeItemContentPlaylist
import com.maxrave.simpmusic.ui.component.LibraryGridCells
import com.maxrave.simpmusic.ui.component.RippleIconButton
import com.maxrave.simpmusic.ui.icon.Refresh
import com.maxrave.simpmusic.ui.icon.SimpIcons
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.spotifyapp.SpotifyListInfo
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyOptions
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.liked_songs
import simpmusic.composeapp.generated.resources.spotify
import simpmusic.composeapp.generated.resources.spotify_no_playlists
import simpmusic.composeapp.generated.resources.spotify_playlists

class SpotifyListsViewModel(
    options: SpotifyOptions,
    private val lists: SpotifyLists?,
) : ViewModel() {
    private val _playlists = MutableStateFlow<Loaded<List<SpotifyListInfo>>>(Loaded.Loading)
    internal val playlists: StateFlow<Loaded<List<SpotifyListInfo>>> = _playlists
    private var loading: Job? = null

    val shown: StateFlow<Boolean> =
        (if (lists == null) flowOf(false) else options.playlists).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    fun load() {
        val source = lists ?: return
        if (loading?.isActive == true) return
        _playlists.value = Loaded.Loading
        loading = viewModelScope.launch { _playlists.value = load { source.playlists() } }
    }
}

/** The chip in Library's row that opens the Spotify playlists. Nothing until the user switched them on. */
@Composable
fun SpotifyLibraryChip(
    navController: NavController,
    backdrop: PlatformBackdrop?,
    viewModel: SpotifyListsViewModel = koinViewModel(),
) {
    val shown by viewModel.shown.collectAsStateWithLifecycle()
    if (shown) {
        Chip(text = stringResource(Res.string.spotify), backdrop = backdrop) { navController.navigate(SpotifyListsDestination) }
    }
}

@Composable
internal fun SpotifyListsScreen(
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: SpotifyListsViewModel = koinViewModel(),
) {
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (playlists !is Loaded.Here) viewModel.load() }

    SpotifyPage(
        title = stringResource(Res.string.spotify_playlists),
        innerPadding = innerPadding,
        onBack = { navController.navigateUp() },
        actions = {
            Box(Modifier.padding(horizontal = 5.dp)) {
                RippleIconButton(SimpIcons.Refresh, Modifier.size(32.dp), true, tint = MaterialTheme.colorScheme.onBackground) { viewModel.load() }
            }
        },
    ) { padding ->
        when (val state = playlists) {
            Loaded.Loading -> CenterLoadingBox(Modifier.fillMaxSize())
            is Loaded.Failed -> TroublePage(state.kind, viewModel::load)
            is Loaded.Here ->
                if (state.value.isEmpty()) {
                    MessagePage(stringResource(Res.string.spotify_no_playlists))
                } else {
                    val grid = rememberLazyGridState()
                    LazyVerticalGrid(columns = LibraryGridCells, contentPadding = padding, state = grid) {
                        items(state.value, key = { it.id }) { SpotifyCard(it, navController, fillMaxWidth = true) }
                        item(span = { GridItemSpan(maxLineSpan) }) { EndOfPage() }
                    }
                    VerticalScrollBar(grid, Modifier.padding(top = padding.calculateTopPadding(), bottom = DesktopMiniPlayerClearance))
                }
        }
    }
}

/** A Spotify playlist as Home and Library show playlists. */
@Composable
internal fun SpotifyCard(
    list: SpotifyListInfo,
    navController: NavController,
    fillMaxWidth: Boolean = false,
) {
    val name = if (list.isLikedSongs) stringResource(Res.string.liked_songs) else list.name
    val card: HomeContentType =
        list.imageUrl?.let {
            PlaylistsResult(
                author = list.owner.orEmpty(),
                browseId = list.id,
                category = "",
                itemCount = "",
                resultType = "",
                thumbnails = listOf(Thumbnail(300, it, 300)),
                title = name,
            )
        }
            // SimpMusic draws a tile with the name for a playlist without a picture.
            ?: LocalPlaylistEntity(title = name)
    HomeItemContentPlaylist(
        onClick = { navController.navigate(SpotifyListDestination(list.id, name)) },
        data = card,
        fillMaxWidth = fillMaxWidth,
    )
}
