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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.EndOfPage
import com.maxrave.simpmusic.ui.component.rememberHolderPainter
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.ui.icon.DragHandle
import com.maxrave.simpmusic.ui.icon.PlayCircle
import com.maxrave.simpmusic.ui.icon.Sensors
import com.maxrave.simpmusic.ui.icon.Shuffle
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.ownmusic.OwnPage
import org.simpmusic.fork.ownmusic.ownCoverText
import org.simpmusic.fork.sources.model.ItemKind
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.delete
import simpmusic.composeapp.generated.resources.delete_playlist
import simpmusic.composeapp.generated.resources.own_playlist_delete_ask
import simpmusic.composeapp.generated.resources.own_playlist_delete_info
import simpmusic.composeapp.generated.resources.own_playlist_order
import simpmusic.composeapp.generated.resources.play_all
import simpmusic.composeapp.generated.resources.shuffle
import simpmusic.composeapp.generated.resources.start_radio

/** The page of an album, artist, playlist or genre of the user's own. */
@Composable
internal fun OwnPageView(
    key: String,
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: OwnPageViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playingId by viewModel.nowPlayingVideoId.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var deleting by remember { mutableStateOf(false) }
    LaunchedEffect(key) { viewModel.open(key) }
    LaunchedEffect(state.deleted) { if (state.deleted) navController.navigateUp() }
    LaunchedEffect(listState) {
        snapshotFlow { (listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to listState.layoutInfo.totalItemsCount }
            .collect { (last, all) -> if (all > 0 && last >= all - LOAD_AHEAD) viewModel.more() }
    }
    Column {
        OwnAppBar("", navController) {
            if (state.page?.editable == true) {
                Row {
                    IconButton(onClick = viewModel::startOrdering) {
                        Icon(SimpIcons.DragHandle, contentDescription = stringResource(Res.string.own_playlist_order))
                    }
                    IconButton(onClick = { deleting = true }) {
                        Icon(SimpIcons.Delete, contentDescription = stringResource(Res.string.delete_playlist))
                    }
                }
            }
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = innerPadding.calculateBottomPadding()),
            modifier = Modifier.fillMaxSize(),
        ) {
            state.page?.let { page ->
                item(key = "header") { Header(page, state.hasRadio, viewModel) }
                // By position: a playlist may hold a song twice.
                itemsIndexed(page.songs) { index, song ->
                    OwnSongRow(
                        song = song,
                        playingId = playingId,
                        navController = navController,
                        onPlay = { viewModel.play(index) },
                        index = index.takeIf { page.key.kind == ItemKind.Album },
                        onRemove = if (page.editable) ({ viewModel.remove(page, index) }) else null,
                    )
                }
                items(page.albums, key = { it.key.toString() }) { OwnRow(OwnItem.Album(it), playingId, navController) {} }
            }
            item(key = "end") {
                val problem = state.problem
                when {
                    problem != null -> OwnProblem(problem) { viewModel.retry(key) }
                    state.loading -> CenterLoadingBox(Modifier.fillMaxWidth().padding(24.dp))
                    else -> EndOfPage()
                }
            }
        }
        VerticalScrollBar(scrollState = listState, modifier = Modifier.padding(bottom = DesktopMiniPlayerClearance))
    }
    state.page?.let { page ->
        if (state.ordering) OwnOrderSheet(page.songs, onSave = viewModel::order, onDismiss = viewModel::stopOrdering)
        if (deleting) {
            OwnConfirm(
                title = stringResource(Res.string.own_playlist_delete_ask, page.title),
                text = stringResource(Res.string.own_playlist_delete_info, page.subtitle),
                action = stringResource(Res.string.delete),
                onDismiss = { deleting = false },
                onConfirm = viewModel::delete,
            )
        }
    }
}

@Composable
private fun Header(
    page: OwnPage,
    hasRadio: Boolean,
    viewModel: OwnPageViewModel,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp)) {
        if (page.cover != null) {
            AsyncImage(
                model = ownCoverText(page.cover, page.key),
                placeholder = rememberHolderPainter(),
                error = rememberHolderPainter(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(220.dp).clip(if (page.key.kind == ItemKind.Artist) CircleShape else RoundedCornerShape(8.dp)),
            )
        }
        Text(
            text = page.title,
            style = typo().titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(text = page.subtitle, style = typo().bodyMedium, textAlign = TextAlign.Center)
        if (page.songs.isNotEmpty() || page.albums.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                IconButton(onClick = { viewModel.playAll(shuffled = true) }, modifier = Modifier.size(56.dp)) {
                    Icon(SimpIcons.Shuffle, contentDescription = stringResource(Res.string.shuffle), modifier = Modifier.size(28.dp))
                }
                IconButton(onClick = { viewModel.playAll(shuffled = false) }, modifier = Modifier.size(56.dp)) {
                    Icon(SimpIcons.PlayCircle, contentDescription = stringResource(Res.string.play_all), modifier = Modifier.size(56.dp))
                }
                if (hasRadio) {
                    IconButton(onClick = viewModel::startRadio, modifier = Modifier.size(56.dp)) {
                        Icon(SimpIcons.Sensors, contentDescription = stringResource(Res.string.start_radio), modifier = Modifier.size(28.dp))
                    }
                }
                KeepPageButton(page)
            }
        }
    }
}

private const val LOAD_AHEAD = 20
