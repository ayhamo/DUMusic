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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.simpmusic.expect.ui.DesktopMiniPlayerClearance
import com.maxrave.simpmusic.expect.ui.VerticalScrollBar
import com.maxrave.simpmusic.ui.component.EndOfPage
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.spotify_sync
import simpmusic.composeapp.generated.resources.spotify_sync_about
import simpmusic.composeapp.generated.resources.spotify_sync_account
import simpmusic.composeapp.generated.resources.spotify_sync_disconnect
import simpmusic.composeapp.generated.resources.spotify_sync_disconnect_info
import simpmusic.composeapp.generated.resources.spotify_sync_now
import simpmusic.composeapp.generated.resources.spotify_sync_now_info
import simpmusic.composeapp.generated.resources.spotify_sync_off_info
import simpmusic.composeapp.generated.resources.turn_off

/** Two-way sync: connect, choose, preview, turn on, and what the last run did. */
@Composable
internal fun SpotifySyncScreen(
    innerPadding: PaddingValues,
    navController: NavController,
    viewModel: SpotifySyncViewModel = koinViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val account = state.account

    SpotifyPage(title = stringResource(Res.string.spotify_sync), innerPadding = innerPadding, onBack = { navController.navigateUp() }) { padding ->
        val listState = rememberLazyListState()
        LazyColumn(state = listState, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item(key = "about") {
                Text(text = stringResource(Res.string.spotify_sync_about), style = typo().bodyMedium, modifier = Modifier.padding(horizontal = 23.dp))
            }
            if (account == null || state.connectionEnded) {
                item(key = "connect") { SyncConnectCard(state, viewModel) }
            }
            if (account != null) {
                if (!state.connectionEnded) item(key = "choice") { SyncChoiceCard(state, viewModel) }
                item(key = "account") {
                    SettingGroup(title = stringResource(Res.string.spotify_sync_account, account), modifier = Modifier.padding(horizontal = 16.dp)) {
                        if (state.choice.any) {
                            SettingItem(
                                title = stringResource(Res.string.spotify_sync_now),
                                subtitle = stringResource(Res.string.spotify_sync_now_info),
                                isEnable = !state.running,
                                onClick = viewModel::syncNow,
                            )
                            SettingItem(
                                title = stringResource(Res.string.turn_off),
                                subtitle = stringResource(Res.string.spotify_sync_off_info),
                                onClick = viewModel::turnOff,
                            )
                        }
                        SettingItem(
                            title = stringResource(Res.string.spotify_sync_disconnect),
                            subtitle = stringResource(Res.string.spotify_sync_disconnect_info),
                            onClick = viewModel::disconnect,
                        )
                    }
                }
            }
            if (state.running) item(key = "running") { LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 23.dp)) }
            state.report?.let { report -> item(key = "report") { SyncReportCard(report, enabled = !state.running, viewModel) } }
            item(key = "end") { EndOfPage() }
        }
        VerticalScrollBar(listState, Modifier.padding(top = padding.calculateTopPadding(), bottom = DesktopMiniPlayerClearance))
    }
}
