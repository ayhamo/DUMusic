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

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavController
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.getKoin
import org.koin.compose.koinInject
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyOptions
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.spotify_history
import simpmusic.composeapp.generated.resources.spotify_history_info
import simpmusic.composeapp.generated.resources.spotify_library
import simpmusic.composeapp.generated.resources.spotify_made_for_you
import simpmusic.composeapp.generated.resources.spotify_mixes_info
import simpmusic.composeapp.generated.resources.spotify_playlists
import simpmusic.composeapp.generated.resources.spotify_playlists_info
import simpmusic.composeapp.generated.resources.spotify_sync
import simpmusic.composeapp.generated.resources.spotify_sync_info

/** Settings, "Spotify library": what of Spotify the app shows. Missing where the platform can't read Spotify. */
@Composable
fun SpotifySettingsGroup(
    navController: NavController,
    options: SpotifyOptions = koinInject(),
) {
    val koin = getKoin()
    if (koin.getOrNull<SpotifyLists>() == null) return
    val scope = rememberCoroutineScope()
    val signedIn by options.signedIn.collectAsState(false)
    val playlists by options.playlists.collectAsState(false)
    val mixes by options.mixes.collectAsState(false)

    SettingGroup(title = stringResource(Res.string.spotify_library)) {
        SettingItem(
            title = stringResource(Res.string.spotify_playlists),
            subtitle = stringResource(Res.string.spotify_playlists_info),
            switch = (playlists to { scope.launch { options.setPlaylists(it) } }),
            isEnable = signedIn,
        )
        SettingItem(
            title = stringResource(Res.string.spotify_made_for_you),
            subtitle = stringResource(Res.string.spotify_mixes_info),
            switch = (mixes to { scope.launch { options.setMixes(it) } }),
            isEnable = signedIn,
        )
        SettingItem(
            title = stringResource(Res.string.spotify_history),
            subtitle = stringResource(Res.string.spotify_history_info),
            onClick = { navController.navigate(SpotifyHistoryDestination) },
        )
        SettingItem(
            title = stringResource(Res.string.spotify_sync),
            subtitle = stringResource(Res.string.spotify_sync_info),
            onClick = { navController.navigate(SpotifySyncDestination) },
        )
    }
}
