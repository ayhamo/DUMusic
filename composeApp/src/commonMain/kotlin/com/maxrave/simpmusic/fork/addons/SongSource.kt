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
package com.maxrave.simpmusic.fork.addons

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.fork.addons.AddonPlayback
import com.maxrave.simpmusic.fork.canvas.CanvasSheet
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.icon.Check
import com.maxrave.simpmusic.ui.icon.Headphones
import com.maxrave.simpmusic.ui.icon.Refresh
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.icon.Tune
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.addons_song_source
import simpmusic.composeapp.generated.resources.addons_song_source_info
import simpmusic.composeapp.generated.resources.addons_source_auto
import simpmusic.composeapp.generated.resources.addons_upgrade
import simpmusic.composeapp.generated.resources.addons_use_youtube

/** Rows in the playing song's menu, for a song an addon may play. */
@Composable
internal fun AddonMenuRows(
    song: SongEntity,
    lyrics: Lyrics?,
    onSource: () -> Unit,
    hide: () -> Unit,
    viewModel: AddonsViewModel = koinViewModel(),
) {
    val now = playingQuality()?.takeIf { it.videoId == song.videoId && it.changeable } ?: return
    if (!now.looking) {
        ActionButton(icon = SimpIcons.Refresh, text = Res.string.addons_upgrade) {
            viewModel.upgrade()
            hide()
        }
    }
    if (now.addonId != null || now.looking) {
        ActionButton(icon = SimpIcons.Headphones, text = Res.string.addons_use_youtube) {
            viewModel.choose(AddonPlayback.YOUTUBE)
            hide()
        }
    }
    ActionButton(icon = SimpIcons.Tune, text = Res.string.addons_song_source, onClick = onSource)
    SaveSongRow(song, lyrics)
}

/** Where this one song comes from, now and later. Closes when another song plays. */
@Composable
internal fun SongSourceSheet(
    songId: String?,
    onDismiss: () -> Unit,
    viewModel: AddonsViewModel = koinViewModel(),
) {
    if (songId == null || playingQuality()?.videoId != songId) return
    val addons by viewModel.addons.collectAsStateWithLifecycle()
    var picked by remember(songId) { mutableStateOf<String?>(null) }
    LaunchedEffect(songId) { picked = viewModel.choice(songId) }

    CanvasSheet(title = stringResource(Res.string.addons_song_source), onDismiss = onDismiss) { colors ->
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            Text(
                text = stringResource(Res.string.addons_song_source_info),
                style = typo().bodySmall,
                color = colors.subtitle,
                modifier = Modifier.padding(horizontal = 20.dp),
            )
            val sources =
                listOf(null to stringResource(Res.string.addons_source_auto), AddonPlayback.YOUTUBE to "YouTube") +
                    addons.filter { it.enabled && it.usable }.map { it.id to it.name }
            sources.forEach { (id, name) ->
                ActionButton(icon = if (id == picked) SimpIcons.Check else SimpIcons.Headphones, text = null, textString = name) {
                    viewModel.choose(id)
                    onDismiss()
                }
            }
            EndOfModalBottomSheet()
        }
    }
}
