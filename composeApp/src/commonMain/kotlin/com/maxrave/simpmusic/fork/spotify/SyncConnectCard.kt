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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maxrave.simpmusic.expect.copyToClipboard
import com.maxrave.simpmusic.expect.openUrl
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.simpmusic.fork.spotifyapp.SyncState
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.cancel
import simpmusic.composeapp.generated.resources.spotify_sync_client_id
import simpmusic.composeapp.generated.resources.spotify_sync_connect
import simpmusic.composeapp.generated.resources.spotify_sync_connect_failed
import simpmusic.composeapp.generated.resources.spotify_sync_connected_page
import simpmusic.composeapp.generated.resources.spotify_sync_connecting
import simpmusic.composeapp.generated.resources.spotify_sync_port_taken
import simpmusic.composeapp.generated.resources.spotify_sync_refused
import simpmusic.composeapp.generated.resources.spotify_sync_setup
import simpmusic.composeapp.generated.resources.spotify_sync_step_app
import simpmusic.composeapp.generated.resources.spotify_sync_step_app_info
import simpmusic.composeapp.generated.resources.spotify_sync_step_id
import simpmusic.composeapp.generated.resources.spotify_sync_step_id_info
import simpmusic.composeapp.generated.resources.spotify_sync_step_redirect
import simpmusic.composeapp.generated.resources.spotify_sync_step_redirect_info

private const val DASHBOARD = "https://developer.spotify.com/dashboard"

/** The way to the user's own developer app, step by step, and the button that connects to it. */
@Composable
internal fun SyncConnectCard(
    state: SyncState,
    viewModel: SpotifySyncViewModel,
) {
    var clientId by rememberSaveable { mutableStateOf("") }
    val page = "<!doctype html><meta name=viewport content=width=device-width><p style=\"font:1.2em sans-serif;text-align:center;margin:20vh 1em\">" +
        stringResource(Res.string.spotify_sync_connected_page)

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingGroup(title = stringResource(Res.string.spotify_sync_setup)) {
            SettingItem(
                title = stringResource(Res.string.spotify_sync_step_app),
                subtitle = stringResource(Res.string.spotify_sync_step_app_info),
                onClick = { openUrl(DASHBOARD) },
            )
            SettingItem(
                title = stringResource(Res.string.spotify_sync_step_redirect),
                subtitle = stringResource(Res.string.spotify_sync_step_redirect_info, viewModel.redirectAddress),
                onClick = { copyToClipboard("Redirect URI", viewModel.redirectAddress) },
            )
            SettingItem(
                title = stringResource(Res.string.spotify_sync_step_id),
                subtitle = stringResource(Res.string.spotify_sync_step_id_info),
            )
        }
        OutlinedTextField(
            value = clientId,
            onValueChange = { clientId = it.trim() },
            label = { Text(text = stringResource(Res.string.spotify_sync_client_id), color = LocalContentColor.current) },
            isError = clientId.isNotEmpty() && !viewModel.isClientId(clientId),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.connecting) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(text = stringResource(Res.string.spotify_sync_connecting), style = typo().bodyMedium)
            TextButton(onClick = viewModel::stopConnecting) { Text(stringResource(Res.string.cancel)) }
        } else {
            state.connectTrouble?.let { Text(text = connectTroubleText(it), style = typo().bodyMedium) }
            Button(onClick = { viewModel.connect(clientId, page) }, enabled = viewModel.isClientId(clientId)) {
                Text(text = stringResource(Res.string.spotify_sync_connect), color = LocalContentColor.current)
            }
        }
    }
}

@Composable
private fun connectTroubleText(trouble: SyncState.ConnectTrouble): String =
    stringResource(
        when (trouble) {
            SyncState.ConnectTrouble.Refused -> Res.string.spotify_sync_refused
            SyncState.ConnectTrouble.PortTaken -> Res.string.spotify_sync_port_taken
            SyncState.ConnectTrouble.Failed -> Res.string.spotify_sync_connect_failed
        },
    )
