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

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.simpmusic.expect.openUrl
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.ui.component.EndOfPage
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.simpmusic.fork.spotifyapp.HistoryImportInfo
import org.simpmusic.fork.spotifyapp.HistoryState
import org.simpmusic.fork.spotifyapp.UnmatchedSong
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.spotify_history
import simpmusic.composeapp.generated.resources.spotify_history_already
import simpmusic.composeapp.generated.resources.spotify_history_choose
import simpmusic.composeapp.generated.resources.spotify_history_choose_info
import simpmusic.composeapp.generated.resources.spotify_history_counts
import simpmusic.composeapp.generated.resources.spotify_history_damaged
import simpmusic.composeapp.generated.resources.spotify_history_failed
import simpmusic.composeapp.generated.resources.spotify_history_finding
import simpmusic.composeapp.generated.resources.spotify_history_get
import simpmusic.composeapp.generated.resources.spotify_history_get_info
import simpmusic.composeapp.generated.resources.spotify_history_import
import simpmusic.composeapp.generated.resources.spotify_history_imported
import simpmusic.composeapp.generated.resources.spotify_history_imports
import simpmusic.composeapp.generated.resources.spotify_history_none
import simpmusic.composeapp.generated.resources.spotify_history_note
import simpmusic.composeapp.generated.resources.spotify_history_nothing_new
import simpmusic.composeapp.generated.resources.spotify_history_plays
import simpmusic.composeapp.generated.resources.spotify_history_reading
import simpmusic.composeapp.generated.resources.spotify_history_undo
import simpmusic.composeapp.generated.resources.spotify_history_undo_failed
import simpmusic.composeapp.generated.resources.spotify_history_undo_info
import simpmusic.composeapp.generated.resources.spotify_history_undo_title
import simpmusic.composeapp.generated.resources.spotify_history_undoing
import simpmusic.composeapp.generated.resources.spotify_history_undone
import simpmusic.composeapp.generated.resources.spotify_history_unmatched

private const val DOWNLOAD_PAGE = "https://www.spotify.com/account/privacy/"

/** Brings the history from Spotify's data download into the statistics: choose files, see what came of it, undo. */
@Composable
internal fun SpotifyHistoryScreen(
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: SpotifyHistoryViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val unmatched by viewModel.unmatched.collectAsStateWithLifecycle()
    var undoing by remember { mutableStateOf<HistoryImportInfo?>(null) }
    var correcting by remember { mutableStateOf<UnmatchedSong?>(null) }
    val pickFiles = historyFilePicker(viewModel::import)

    SpotifyPage(title = stringResource(Res.string.spotify_history), innerPadding = innerPadding, onBack = { navController.navigateUp() }) { padding ->
        val listState = rememberLazyListState()
        LazyColumn(state = listState, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(key = "import") {
                SettingGroup(
                    title = stringResource(Res.string.spotify_history_import),
                    modifier = Modifier.padding(horizontal = 16.dp),
                    footer = { Text(text = stringResource(Res.string.spotify_history_note), style = typo().bodySmall) },
                ) {
                    SettingItem(
                        title = stringResource(Res.string.spotify_history_get),
                        subtitle = stringResource(Res.string.spotify_history_get_info),
                        onClick = { openUrl(DOWNLOAD_PAGE) },
                    )
                    SettingItem(
                        title = stringResource(Res.string.spotify_history_choose),
                        subtitle = stringResource(Res.string.spotify_history_choose_info),
                        isEnable = !state.busy,
                        onClick = pickFiles,
                    )
                }
            }
            item(key = "status") { HistoryStatus(state) }
            if (state.imports.isNotEmpty()) {
                item(key = "imports") {
                    SettingGroup(title = stringResource(Res.string.spotify_history_imports), modifier = Modifier.padding(horizontal = 16.dp)) {
                        state.imports.forEach { import ->
                            SettingItem(
                                title = "${shortTime(import.startedAtMs)} · ${import.files}",
                                subtitle = import.summary(),
                                isEnable = !state.busy,
                                onClick = { undoing = import },
                            )
                        }
                    }
                }
            }
            if (unmatched.isNotEmpty()) {
                item(key = "unmatched title") {
                    Text(
                        text = stringResource(Res.string.spotify_history_unmatched),
                        style = typo().bodyMedium,
                        modifier = Modifier.padding(horizontal = 23.dp),
                    )
                }
                items(unmatched, key = { it.key }) { song ->
                    SettingItem(
                        title = song.title,
                        subtitle = "${song.artists} · ${stringResource(Res.string.spotify_history_plays, song.plays)}",
                        onClick = { correcting = song },
                    )
                }
            }
            item(key = "end") { EndOfPage() }
        }
        VerticalScrollBar(listState, Modifier.padding(top = padding.calculateTopPadding(), bottom = DesktopMiniPlayerClearance))
    }

    undoing?.let { import ->
        ConfirmDialog(
            title = stringResource(Res.string.spotify_history_undo_title),
            text = stringResource(Res.string.spotify_history_undo_info, import.report.added),
            confirm = stringResource(Res.string.spotify_history_undo),
            onConfirm = { viewModel.undo(import.id) },
            onDismiss = { undoing = null },
        )
    }
    correcting?.let { song ->
        CorrectMatchSheet(
            key = song.key,
            title = song.title,
            artists = song.artists,
            chosenId = song.guess?.videoId,
            onChosen = { viewModel.corrected() },
            onDismiss = { correcting = null },
        )
    }
}

/** What is going on, or how the last import or undo ended. */
@Composable
private fun HistoryStatus(state: HistoryState) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 23.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val reading = state.reading
        val text =
            when {
                reading != null -> stringResource(Res.string.spotify_history_reading, reading.read, reading.added)
                state.undoing != null -> stringResource(Res.string.spotify_history_undoing)
                else -> state.outcome?.let { outcomeText(it) }
            }
        if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (text != null) Text(text = text, style = typo().bodyMedium)
        if (state.songsToFind > 0) Text(text = stringResource(Res.string.spotify_history_finding, state.songsToFind), style = typo().bodySmall)
    }
}

@Composable
private fun outcomeText(outcome: HistoryState.Outcome): String =
    stringResource(
        when (outcome) {
            HistoryState.Outcome.Imported -> Res.string.spotify_history_imported
            HistoryState.Outcome.NothingNew -> Res.string.spotify_history_nothing_new
            HistoryState.Outcome.NoHistory -> Res.string.spotify_history_none
            HistoryState.Outcome.Failed -> Res.string.spotify_history_failed
            HistoryState.Outcome.Undone -> Res.string.spotify_history_undone
            HistoryState.Outcome.UndoFailed -> Res.string.spotify_history_undo_failed
        },
    )

@Composable
private fun HistoryImportInfo.summary(): String =
    listOfNotNull(
        stringResource(Res.string.spotify_history_counts, counted, waiting, tooShort),
        report.alreadyThere.takeIf { it > 0 }?.let { stringResource(Res.string.spotify_history_already, it) },
        report.damagedFiles.takeIf { it.isNotEmpty() }?.let { stringResource(Res.string.spotify_history_damaged, it.joinToString(", ")) },
    ).joinToString("\n")
