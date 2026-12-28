/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.maxrave.domain.fork.ForkPrefs
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.fork.addons.AddonsSettingsGroup
import com.maxrave.simpmusic.fork.canvas.CanvasSettingsGroup
import com.maxrave.simpmusic.fork.own.OwnMusicSettings
import com.maxrave.simpmusic.fork.spotify.SpotifySettingsGroup
import com.maxrave.simpmusic.getPlatform
import com.maxrave.simpmusic.ui.component.MixFilesSettings
import com.maxrave.simpmusic.ui.component.SettingGroup
import com.maxrave.simpmusic.ui.component.SettingItem
import com.maxrave.simpmusic.ui.theme.typo
import com.maxrave.simpmusic.viewModel.SettingsViewModel
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.automix_apple_beats
import simpmusic.composeapp.generated.resources.automix_apple_beats_description
import simpmusic.composeapp.generated.resources.automix_v2
import simpmusic.composeapp.generated.resources.automix_v2_description
import simpmusic.composeapp.generated.resources.balance_media_loudness
import simpmusic.composeapp.generated.resources.fork_crossfade_on_skip
import simpmusic.composeapp.generated.resources.fork_crossfade_on_skip_description
import simpmusic.composeapp.generated.resources.fork_crossfade_on_skip_needs
import simpmusic.composeapp.generated.resources.fork_playback_lyrics
import simpmusic.composeapp.generated.resources.fork_settings
import simpmusic.composeapp.generated.resources.fork_settings_info
import simpmusic.composeapp.generated.resources.fork_surround
import simpmusic.composeapp.generated.resources.fork_surround_description
import simpmusic.composeapp.generated.resources.lyrics_duet_sides
import simpmusic.composeapp.generated.resources.lyrics_duet_sides_description
import simpmusic.composeapp.generated.resources.normalize_volume
import simpmusic.composeapp.generated.resources.not_available_while_casting

/** Fork settings: all our groups on the settings page, together under one heading. */
fun LazyListScope.forkSettings(
    viewModel: SettingsViewModel,
    navController: NavController,
    casting: Boolean,
    searching: Boolean,
) {
    if (!searching) {
        item(key = "fork_heading") {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 40.dp)) {
                Text(stringResource(Res.string.fork_settings), style = typo().titleLarge)
                Text(
                    stringResource(Res.string.fork_settings_info),
                    style = typo().bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    // iOS has its own player, without these mixes
    if (getPlatform() != Platform.iOS) item(key = "fork_automix") { AutomixGroup(viewModel, casting) }
    item(key = "canvas") {
        CanvasSettingsGroup(onAlert = viewModel::setAlertData, onConfirm = viewModel::setBasicAlertData)
    }
    item(key = "fork_playback") { PlaybackGroup(viewModel, casting) }
    item(key = "addons") { AddonsSettingsGroup() }
    item(key = "own_music") { OwnMusicSettings() }
    item(key = "spotify_library") { SpotifySettingsGroup(navController) }
}

@Composable
private fun AutomixGroup(
    viewModel: SettingsViewModel,
    casting: Boolean,
) {
    val on by viewModel.automixOn.collectAsStateWithLifecycle()
    val apple by viewModel.automixAppleBeats.collectAsStateWithLifecycle()
    SettingGroup(title = stringResource(Res.string.automix_v2)) {
        SettingItem(
            title = stringResource(Res.string.automix_v2),
            subtitle = stringResource(if (casting) Res.string.not_available_while_casting else Res.string.automix_v2_description),
            smallSubtitle = true,
            switch = (on to { viewModel.setAutomixOn(it) }),
            isEnable = !casting,
        )
        AnimatedVisibility(visible = on) {
            Column {
                SettingItem(
                    title = stringResource(Res.string.automix_apple_beats),
                    subtitle = stringResource(Res.string.automix_apple_beats_description),
                    smallSubtitle = true,
                    switch = (apple to { viewModel.setAutomixAppleBeats(it) }),
                    isEnable = !casting,
                )
                MixFilesSettings()
            }
        }
    }
}

@Composable
private fun PlaybackGroup(
    viewModel: SettingsViewModel,
    casting: Boolean,
) {
    val normalize by viewModel.normalizeVolume.collectAsStateWithLifecycle()
    val duetSides by viewModel.duetSides.collectAsStateWithLifecycle()
    val blends by viewModel.crossfadeEnabled.collectAsStateWithLifecycle() // Automix switches it on too
    SettingGroup(title = stringResource(Res.string.fork_playback_lyrics)) {
        if (getPlatform() == Platform.Desktop) {
            SettingItem(
                title = stringResource(Res.string.normalize_volume),
                subtitle = stringResource(Res.string.balance_media_loudness),
                switch = ((normalize == DataStoreManager.TRUE) to { viewModel.setNormalizeVolume(it) }),
            )
            ForkSwitchItem(
                key = ForkPrefs.SURROUND_PASSTHROUGH,
                title = stringResource(Res.string.fork_surround),
                subtitle = stringResource(Res.string.fork_surround_description),
            )
        }
        if (getPlatform() != Platform.iOS) {
            ForkSwitchItem(
                key = ForkPrefs.CROSSFADE_ON_SKIP,
                title = stringResource(Res.string.fork_crossfade_on_skip),
                subtitle =
                    stringResource(
                        when {
                            casting -> Res.string.not_available_while_casting
                            !blends -> Res.string.fork_crossfade_on_skip_needs
                            else -> Res.string.fork_crossfade_on_skip_description
                        },
                    ),
                enabled = !casting && blends,
            )
        }
        SettingItem(
            title = stringResource(Res.string.lyrics_duet_sides),
            subtitle = stringResource(Res.string.lyrics_duet_sides_description),
            switch = (duetSides to { viewModel.setDuetSides(it) }),
        )
    }
}
