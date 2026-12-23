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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.domain.utils.toSongEntity
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.ui.component.CenterLoadingBox
import com.maxrave.simpmusic.ui.component.EndOfPage
import com.maxrave.simpmusic.ui.component.NowPlayingBottomSheet
import com.maxrave.simpmusic.ui.component.RippleIconButton
import com.maxrave.simpmusic.ui.component.SongFullWidthItems
import com.maxrave.simpmusic.ui.icon.PlayCircle
import com.maxrave.simpmusic.ui.icon.Shuffle
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.SharedViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf
import org.simpmusic.fork.spotifyapp.Found
import org.simpmusic.fork.spotifyapp.SpotifyRow
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.retry
import simpmusic.composeapp.generated.resources.spotify_check_match
import simpmusic.composeapp.generated.resources.spotify_find_match
import simpmusic.composeapp.generated.resources.spotify_list_count
import simpmusic.composeapp.generated.resources.spotify_list_hint
import simpmusic.composeapp.generated.resources.spotify_no_songs

/** A Spotify playlist, playing from YouTube Music. Holding a song corrects which one plays. */
@Composable
internal fun SpotifyListScreen(
    list: SpotifyListDestination,
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: SpotifyListViewModel = koinViewModel(key = list.id) { parametersOf(list) },
    sharedViewModel: SharedViewModel = koinInject(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val playingId by viewModel.nowPlayingVideoId.collectAsStateWithLifecycle()
    var correcting by remember { mutableStateOf<SpotifyRow?>(null) }
    var menuOf by remember { mutableStateOf<SpotifyRow?>(null) }

    SpotifyPage(
        title = list.name,
        subtitle = if (state.rows.isEmpty()) null else stringResource(Res.string.spotify_list_count, state.playable, state.rows.size),
        innerPadding = innerPadding,
        onBack = { navController.navigateUp() },
        actions = {
            RippleIconButton(SimpIcons.PlayCircle, Modifier.size(48.dp), true, tint = MaterialTheme.colorScheme.onBackground) { viewModel.play() }
            Box(Modifier.padding(horizontal = 5.dp)) {
                RippleIconButton(SimpIcons.Shuffle, Modifier.size(32.dp), true, tint = MaterialTheme.colorScheme.onBackground) { viewModel.shuffle() }
            }
        },
    ) { padding ->
        val trouble = state.trouble
        when {
            state.rows.isEmpty() && state.working -> CenterLoadingBox(Modifier.fillMaxSize())
            state.rows.isEmpty() && trouble != null -> TroublePage(trouble, viewModel::load)
            state.rows.isEmpty() -> MessagePage(stringResource(Res.string.spotify_no_songs))
            else -> {
                val listState = rememberLazyListState()
                LazyColumn(state = listState, contentPadding = padding) {
                    item(key = "status") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 23.dp, vertical = 6.dp)) {
                            when {
                                state.working -> LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 6.dp))
                                trouble != null -> {
                                    Text(text = troubleText(trouble), style = typo().bodySmall)
                                    TextButton(onClick = viewModel::load) { Text(stringResource(Res.string.retry)) }
                                }
                            }
                            Text(text = stringResource(Res.string.spotify_list_hint), style = typo().bodySmall)
                        }
                    }
                    itemsIndexed(state.rows) { _, row ->
                        SongFullWidthItems(
                            track = row.shown(),
                            isPlaying = row.track != null && row.track?.videoId == playingId,
                            modifier = Modifier.fillMaxWidth().alpha(if (row.track == null) 0.55f else 1f),
                            onMoreClickListener = row.track?.let { { _ -> menuOf = row } },
                            onClickListener = { if (row.track != null) viewModel.play(row) else if (row.key != null) correcting = row },
                            onLongClick = row.key?.let { { _ -> correcting = row } },
                            onAddToQueue = row.track?.let { track -> { _ -> sharedViewModel.addListToQueue(arrayListOf(track)) } },
                            rightView = { MatchButton(row) { correcting = row } },
                        )
                    }
                    item(key = "end") { EndOfPage() }
                }
                VerticalScrollBar(listState, Modifier.padding(top = padding.calculateTopPadding(), bottom = DesktopMiniPlayerClearance))
            }
        }
    }

    correcting?.let { row ->
        CorrectMatchSheet(
            key = row.key.orEmpty(),
            title = row.title,
            artists = row.artists,
            chosenId = row.track?.videoId,
            onChosen = { viewModel.corrected(row.key.orEmpty(), it) },
            onDismiss = { correcting = null },
        )
    }
    menuOf?.track?.let { track ->
        NowPlayingBottomSheet(onDismiss = { menuOf = null }, navController = navController, song = track.toSongEntity())
    }
}

/** Asks for a look at a song that was only guessed, or not found. */
@Composable
private fun MatchButton(
    row: SpotifyRow,
    onClick: () -> Unit,
) {
    val text =
        when (row.found) {
            Found.Guess -> Res.string.spotify_check_match
            Found.Missing -> Res.string.spotify_find_match
            Found.Looking, Found.Sure -> return
        }
    if (row.key != null) TextButton(onClick = onClick) { Text(text = stringResource(text), style = typo().bodySmall) }
}
