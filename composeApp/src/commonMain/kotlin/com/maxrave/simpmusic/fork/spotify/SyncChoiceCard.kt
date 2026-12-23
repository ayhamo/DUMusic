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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.simpmusic.fork.spotifyapp.NamedPlaylist
import org.simpmusic.fork.spotifyapp.SpotifyTrouble
import org.simpmusic.fork.spotifyapp.SyncForecast
import org.simpmusic.fork.spotifyapp.SyncState
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.liked_songs
import simpmusic.composeapp.generated.resources.spotify
import simpmusic.composeapp.generated.resources.spotify_sync_all_playlists
import simpmusic.composeapp.generated.resources.spotify_sync_all_playlists_info
import simpmusic.composeapp.generated.resources.spotify_sync_ended
import simpmusic.composeapp.generated.resources.spotify_sync_forecast
import simpmusic.composeapp.generated.resources.spotify_sync_forecast_joined
import simpmusic.composeapp.generated.resources.spotify_sync_forecast_likes
import simpmusic.composeapp.generated.resources.spotify_sync_forecast_new_spotify
import simpmusic.composeapp.generated.resources.spotify_sync_forecast_new_youtube
import simpmusic.composeapp.generated.resources.spotify_sync_forecast_nothing
import simpmusic.composeapp.generated.resources.spotify_sync_likes_info
import simpmusic.composeapp.generated.resources.spotify_sync_likes_unreadable
import simpmusic.composeapp.generated.resources.spotify_sync_pick
import simpmusic.composeapp.generated.resources.spotify_sync_pick_info
import simpmusic.composeapp.generated.resources.spotify_sync_preview
import simpmusic.composeapp.generated.resources.spotify_sync_removals
import simpmusic.composeapp.generated.resources.spotify_sync_removals_info
import simpmusic.composeapp.generated.resources.spotify_sync_turn_on
import simpmusic.composeapp.generated.resources.spotify_sync_what
import simpmusic.composeapp.generated.resources.spotify_sync_youtube

/** What to sync, then what that would do, and only then the button that starts it. */
@Composable
internal fun SyncChoiceCard(
    state: SyncState,
    viewModel: SpotifySyncViewModel,
) {
    val draft by viewModel.draft.collectAsStateWithLifecycle()
    val playlists by viewModel.playlists.collectAsStateWithLifecycle()
    val forecast by viewModel.forecast.collectAsStateWithLifecycle()

    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingGroup(title = stringResource(Res.string.spotify_sync_what)) {
            SettingItem(
                title = stringResource(Res.string.liked_songs),
                subtitle = stringResource(Res.string.spotify_sync_likes_info),
                switch = (draft.likes to { on -> viewModel.change { it.copy(likes = on) } }),
            )
            SettingItem(
                title = stringResource(Res.string.spotify_sync_all_playlists),
                subtitle = stringResource(Res.string.spotify_sync_all_playlists_info),
                switch = (draft.allPlaylists to { on -> viewModel.change { it.copy(allPlaylists = on) } }),
            )
            if (!draft.allPlaylists) {
                SettingItem(
                    title = stringResource(Res.string.spotify_sync_pick),
                    subtitle = stringResource(Res.string.spotify_sync_pick_info, draft.spotifyIds.size + draft.youtubeIds.size),
                    onClick = viewModel::loadPlaylists,
                )
                (playlists as? Loaded.Here)?.value?.let { lists ->
                    PlaylistSwitches(lists.onSpotify, Res.string.spotify, draft.spotifyIds) { ids -> viewModel.change { it.copy(spotifyIds = ids) } }
                    PlaylistSwitches(lists.onYouTube, Res.string.spotify_sync_youtube, draft.youtubeIds) { ids -> viewModel.change { it.copy(youtubeIds = ids) } }
                }
            }
            SettingItem(
                title = stringResource(Res.string.spotify_sync_removals),
                subtitle = stringResource(Res.string.spotify_sync_removals_info),
                switch = (draft.removals to { on -> viewModel.change { it.copy(removals = on) } }),
            )
        }
        if (!draft.allPlaylists) LoadStatus(playlists)
        LoadStatus(forecast)
        when (val shown = forecast) {
            is Loaded.Here -> {
                Forecast(shown.value)
                Button(onClick = viewModel::turnOn) { Text(text = stringResource(Res.string.spotify_sync_turn_on), color = LocalContentColor.current) }
            }
            else ->
                // Nothing to preview while the sync already runs just like this.
                Button(onClick = viewModel::preview, enabled = draft.any && draft != state.choice && shown != Loaded.Loading) {
                    Text(text = stringResource(Res.string.spotify_sync_preview), color = LocalContentColor.current)
                }
        }
    }
}

@Composable
private fun PlaylistSwitches(
    playlists: List<NamedPlaylist>,
    service: StringResource,
    chosen: Set<String>,
    onChosen: (Set<String>) -> Unit,
) {
    playlists.forEach { playlist ->
        SettingItem(
            title = playlist.name,
            subtitle = stringResource(service),
            switch = ((playlist.id in chosen) to { on -> onChosen(if (on) chosen + playlist.id else chosen - playlist.id) }),
        )
    }
}

@Composable
private fun LoadStatus(asked: Loaded<*>?) {
    when (asked) {
        Loaded.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        is Loaded.Failed ->
            Text(
                text = if (asked.kind == SpotifyTrouble.Kind.SignedOut) stringResource(Res.string.spotify_sync_ended) else troubleText(asked.kind),
                style = typo().bodyMedium,
            )
        else -> Unit
    }
}

@Composable
private fun Forecast(forecast: SyncForecast) {
    val lines =
        listOfNotNull(
            when (val likes = forecast.likes) {
                null -> null
                SyncForecast.Likes.Unreadable -> stringResource(Res.string.spotify_sync_likes_unreadable)
                is SyncForecast.Likes.Count ->
                    stringResource(Res.string.spotify_sync_forecast_likes, likes.onBoth, likes.onlySpotify, likes.onlyYouTube)
            },
            playlistLine(Res.string.spotify_sync_forecast_joined, forecast.joined),
            playlistLine(Res.string.spotify_sync_forecast_new_youtube, forecast.newOnYouTube),
            playlistLine(Res.string.spotify_sync_forecast_new_spotify, forecast.newOnSpotify),
        ).ifEmpty { listOf(stringResource(Res.string.spotify_sync_forecast_nothing)) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text = stringResource(Res.string.spotify_sync_forecast), style = typo().labelMedium)
        lines.forEach { Text(text = it, style = typo().bodyMedium) }
    }
}

@Composable
private fun playlistLine(
    text: StringResource,
    names: List<String>,
): String? = if (names.isEmpty()) null else stringResource(text, names.size, names.joinToString(", "))
