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

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.Chip
import com.maxrave.simpmusic.ui.component.EndOfPage
import com.maxrave.simpmusic.ui.component.NormalAppBar
import com.maxrave.simpmusic.ui.icon.ArrowBackIosNew
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.Sort
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.ownmusic.OwnList
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.SongOrder
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.albums
import simpmusic.composeapp.generated.resources.artist
import simpmusic.composeapp.generated.resources.artists
import simpmusic.composeapp.generated.resources.genres
import simpmusic.composeapp.generated.resources.most_played
import simpmusic.composeapp.generated.resources.no_results_found
import simpmusic.composeapp.generated.resources.own_listing
import simpmusic.composeapp.generated.resources.own_music
import simpmusic.composeapp.generated.resources.own_order_random
import simpmusic.composeapp.generated.resources.own_order_recent
import simpmusic.composeapp.generated.resources.own_order_unsorted
import simpmusic.composeapp.generated.resources.own_sign_in_again
import simpmusic.composeapp.generated.resources.playlists
import simpmusic.composeapp.generated.resources.radio
import simpmusic.composeapp.generated.resources.recently_added
import simpmusic.composeapp.generated.resources.retry
import simpmusic.composeapp.generated.resources.songs
import simpmusic.composeapp.generated.resources.sort_by
import simpmusic.composeapp.generated.resources.title

/** Library, "Your music": a chip for each source when there are several, one for each list, then the list. */
@Composable
internal fun OwnLibraryScreen(
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: OwnLibraryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playingId by viewModel.nowPlayingVideoId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    LaunchedEffect(listState) {
        snapshotFlow { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to listState.layoutInfo.totalItemsCount }
            .collect { (last, all) -> if (all > 0 && last >= all - LOAD_AHEAD) viewModel.more() }
    }
    Column {
        OwnAppBar(stringResource(Res.string.own_music), navController) { SortMenu(state, viewModel) }
        if (state.sources.size > 1) {
            Chips(state.sources, { it.account.name }, { it.account.id == state.source?.account?.id }) { viewModel.chooseSource(it.account.id) }
        }
        Chips(state.lists, { stringResource(it.label()) }, { it == state.list }, viewModel::chooseList)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding()),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(state.items, key = { it.key.toString() }) { item ->
                OwnRow(item, playingId, navController) {
                    when (item) {
                        is OwnItem.Song -> viewModel.play(item)
                        is OwnItem.Station -> viewModel.play(item)
                        else -> Unit
                    }
                }
            }
            item(key = "end") {
                val problem = state.problem
                when {
                    problem != null -> OwnProblem(problem, viewModel::reload)
                    state.source?.needsLogin == true -> OwnNote(stringResource(Res.string.own_sign_in_again))
                    state.loading -> CenterLoadingBox(Modifier.fillMaxWidth().padding(24.dp))
                    state.items.isEmpty() ->
                        OwnNote(stringResource(if (state.source?.scanning == true) Res.string.own_listing else Res.string.no_results_found))
                    else -> EndOfPage()
                }
            }
        }
        VerticalScrollBar(scrollState = listState, modifier = Modifier.padding(bottom = DesktopMiniPlayerClearance))
    }
}

@Composable
internal fun OwnAppBar(
    title: String,
    navController: NavController,
    actions: @Composable () -> Unit = {},
) = NormalAppBar(
    title = { Text(text = title, style = typo().titleMedium, maxLines = 1) },
    leftIcon = {
        IconButton(onClick = { navController.navigateUp() }) { Icon(SimpIcons.ArrowBackIosNew, contentDescription = null) }
    },
    rightIcon = { actions() },
)

@Composable
internal fun OwnNote(text: String) = Text(text = text, style = typo().bodyMedium, modifier = Modifier.fillMaxWidth().padding(24.dp))

@Composable
internal fun OwnProblem(
    text: String,
    onRetry: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(24.dp)) {
        Text(text = text, style = typo().bodyMedium)
        TextButton(onClick = onRetry) { Text(text = stringResource(Res.string.retry), style = typo().labelMedium) }
    }
}

@Composable
private fun <T> Chips(
    all: List<T>,
    label: @Composable (T) -> String,
    isSelected: (T) -> Boolean,
    onChoose: (T) -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        all.forEach { one -> Chip(isSelected = isSelected(one), text = label(one)) { onChoose(one) } }
    }
}

/** Only for a list that can be sorted in more than one way. */
@Composable
private fun SortMenu(
    state: OwnLibraryState,
    viewModel: OwnLibraryViewModel,
) {
    val source = state.source?.source ?: return
    var open by remember { mutableStateOf(false) }
    val rows: List<Pair<StringResource, () -> Unit>> =
        when (state.list) {
            OwnList.Songs -> source.songOrders.map { order -> order.label() to { viewModel.sortSongs(order) } }
            OwnList.Albums -> source.albumOrders.map { order -> order.label() to { viewModel.sortAlbums(order) } }
            else -> emptyList()
        }
    if (rows.size < 2) return
    IconButton(onClick = { open = true }) { Icon(SimpIcons.Sort, contentDescription = stringResource(Res.string.sort_by)) }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        rows.forEach { (label, choose) ->
            DropdownMenuItem(
                text = { Text(text = stringResource(label), style = typo().bodyMedium) },
                onClick = {
                    open = false
                    choose()
                },
            )
        }
    }
}

private fun OwnList.label() =
    when (this) {
        OwnList.Songs -> Res.string.songs
        OwnList.Albums -> Res.string.albums
        OwnList.Artists -> Res.string.artists
        OwnList.Playlists -> Res.string.playlists
        OwnList.Genres -> Res.string.genres
        OwnList.Radio -> Res.string.radio
    }

private fun SongOrder.label() =
    when (this) {
        SongOrder.Name -> Res.string.title
        SongOrder.Newest -> Res.string.recently_added
        SongOrder.MostPlayed -> Res.string.most_played
        SongOrder.RecentlyPlayed -> Res.string.own_order_recent
        SongOrder.Random -> Res.string.own_order_random
        SongOrder.Unsorted -> Res.string.own_order_unsorted
    }

internal fun AlbumOrder.label() =
    when (this) {
        AlbumOrder.Name -> Res.string.title
        AlbumOrder.Artist -> Res.string.artist
        AlbumOrder.Newest -> Res.string.recently_added
        AlbumOrder.MostPlayed -> Res.string.most_played
        AlbumOrder.RecentlyPlayed -> Res.string.own_order_recent
        AlbumOrder.Random -> Res.string.own_order_random
    }

private const val LOAD_AHEAD = 20
