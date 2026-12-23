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
// Written for MusicFork in 2026 with code from SimpMusic.
package com.maxrave.simpmusic.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.data.model.lyrics.LyricsOffsetTarget
import com.maxrave.domain.repository.LyricsOffsetRepository
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.audio_output_bluetooth
import simpmusic.composeapp.generated.resources.lyrics_offset_all_songs
import simpmusic.composeapp.generated.resources.lyrics_offset_this_song

/** [LyricsOffsetBar] for every offset that applies now. A tap on its middle goes on to the next: all songs, this song, the headphones. */
@Composable
internal fun LyricsOffsetsBar(
    modifier: Modifier = Modifier,
    containerColor: Color = Color.White.copy(alpha = 0.24f),
    contentColor: Color = Color.White,
    onInteraction: () -> Unit = {},
    repository: LyricsOffsetRepository = koinInject(),
) {
    val offsets by repository.offsets.collectAsStateWithLifecycle(emptyList())
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val shown = offsets.getOrNull(picked) ?: offsets.firstOrNull() ?: return
    LyricsOffsetBar(
        offsetMs = shown.offsetMs,
        onOffsetChange = { offsetMs ->
            onInteraction()
            scope.launch { repository.set(shown.target, offsetMs) }
        },
        modifier = modifier,
        containerColor = containerColor,
        contentColor = contentColor,
        label = shown.target.label(),
        onLabelClick = {
            onInteraction()
            picked = (offsets.indexOf(shown) + 1) % offsets.size
        },
    )
}

@Composable
private fun LyricsOffsetTarget.label(): String =
    when (this) {
        LyricsOffsetTarget.AllSongs -> stringResource(Res.string.lyrics_offset_all_songs)
        is LyricsOffsetTarget.Song -> stringResource(Res.string.lyrics_offset_this_song)
        is LyricsOffsetTarget.Output -> output.name.ifBlank { stringResource(Res.string.audio_output_bluetooth) }
    }
