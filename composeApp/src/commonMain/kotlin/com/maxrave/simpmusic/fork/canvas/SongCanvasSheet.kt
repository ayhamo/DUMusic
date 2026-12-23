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
package com.maxrave.simpmusic.fork.canvas

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.maxrave.fork.canvas.CanvasSource
import com.maxrave.fork.canvas.VideoHit
import com.maxrave.fork.canvas.videoRows
import com.maxrave.simpmusic.extension.formatDuration
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.component.Chip
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SurfaceDarkColors
import com.maxrave.simpmusic.ui.component.SwitchRow
import com.maxrave.simpmusic.ui.icon.Movie
import com.maxrave.simpmusic.ui.icon.MovieOff
import com.maxrave.simpmusic.ui.icon.RestartAlt
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.canvas_not_this_video
import simpmusic.composeapp.generated.resources.canvas_on_this_song
import simpmusic.composeapp.generated.resources.canvas_pick_part
import simpmusic.composeapp.generated.resources.canvas_pick_video
import simpmusic.composeapp.generated.resources.canvas_reset_song
import simpmusic.composeapp.generated.resources.canvas_showing_now
import simpmusic.composeapp.generated.resources.canvas_source_off_info
import simpmusic.composeapp.generated.resources.canvas_video_no_loop
import simpmusic.composeapp.generated.resources.canvas_videos_failed
import simpmusic.composeapp.generated.resources.no_results_found

/** The canvas of one song: each source on or off, another part or another video, and back to the settings' choice. */
@Composable
internal fun SongCanvasSheet(
    songId: String,
    viewModel: SongCanvasViewModel,
    onDismiss: () -> Unit,
) {
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val sourcesOn by viewModel.sourcesOn.collectAsStateWithLifecycle()
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val shownNow by viewModel.shown.collectAsStateWithLifecycle()
    val shown = shownNow?.takeIf { it.songId == songId }
    val loop = shown?.loop

    LaunchedEffect(songId) { viewModel.load(songId) }

    CanvasSheet(title = stringResource(Res.string.canvas_on_this_song), onDismiss = onDismiss) { colors ->
        Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
            CanvasSource.entries.filter { it in sourcesOn }.forEach { source ->
                SwitchRow(
                    title = source.label(),
                    subtitle = stringResource(if (shown?.source == source) Res.string.canvas_showing_now else Res.string.canvas_source_off_info),
                    checked = source !in choice.off,
                    onCheckedChange = { viewModel.switchSource(songId, source, it) },
                    colors = colors,
                    modifier = Modifier.padding(horizontal = 20.dp),
                )
            }
            val rows =
                videoRows(
                    videosOn = CanvasSource.MUSIC_VIDEO in sourcesOn,
                    isSong = true,
                    hasLoop = loop != null,
                    off = CanvasSource.MUSIC_VIDEO in choice.off,
                    showing = loop != null,
                )
            if (rows.pickPart && loop != null && loop.others.isNotEmpty()) {
                Parts(now = loop.startMs, others = loop.others, colors = colors, onPick = viewModel::pickPart)
            }
            if (rows.pickVideo) {
                ActionButton(icon = SimpIcons.Movie, text = Res.string.canvas_pick_video, onClick = viewModel::findVideos)
                Videos(list = videos, current = loop?.videoId, colors = colors, onPick = viewModel::pickVideo)
            }
            if (rows.notThisVideo) {
                ActionButton(icon = SimpIcons.MovieOff, text = Res.string.canvas_not_this_video, onClick = viewModel::rejectVideo)
            }
            if (!choice.isDefault) {
                ActionButton(icon = SimpIcons.RestartAlt, text = Res.string.canvas_reset_song) { viewModel.reset(songId) }
            }
            EndOfModalBottomSheet()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Parts(
    now: Long,
    others: List<Long>,
    colors: SurfaceDarkColors,
    onPick: (Long) -> Unit,
) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(text = stringResource(Res.string.canvas_pick_part), style = typo().titleSmall, color = colors.content)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (others + now).sorted().forEach { part ->
                Chip(isSelected = part == now, text = formatDuration(part)) { if (part != now) onPick(part) }
            }
        }
    }
}

@Composable
private fun Videos(
    list: VideoList,
    current: String?,
    colors: SurfaceDarkColors,
    onPick: (String) -> Unit,
) {
    when (list) {
        VideoList.Closed -> Unit

        VideoList.Loading -> CircularProgressIndicator(modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp).size(24.dp), strokeWidth = 2.dp)

        VideoList.Failed -> Note(stringResource(Res.string.canvas_videos_failed), colors)

        is VideoList.Ready -> {
            if (list.videos.isEmpty()) Note(stringResource(Res.string.no_results_found), colors)
            list.videos.forEach { video ->
                val useless = video.id in list.useless
                VideoRow(
                    video = video,
                    note =
                        when {
                            useless -> stringResource(Res.string.canvas_video_no_loop)
                            video.id == current -> stringResource(Res.string.canvas_showing_now)
                            else -> "${video.channel} · ${formatDuration(video.lengthSec * 1000)}"
                        },
                    trying = video.id == list.trying,
                    enabled = !useless && list.trying == null && video.id != current,
                    colors = colors,
                    onClick = { onPick(video.id) },
                )
            }
        }
    }
}

@Composable
private fun VideoRow(
    video: VideoHit,
    note: String,
    trying: Boolean,
    enabled: Boolean,
    colors: SurfaceDarkColors,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        AsyncImage(
            model = "https://i.ytimg.com/vi/${video.id}/mqdefault.jpg",
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 80.dp, height = 45.dp).clip(RoundedCornerShape(4.dp)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = video.title, style = typo().titleSmall, color = colors.content, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(text = note, style = typo().bodySmall, color = colors.subtitle, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trying) CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
    }
}

@Composable
private fun Note(
    text: String,
    colors: SurfaceDarkColors,
) = Text(text = text, style = typo().bodySmall, color = colors.subtitle, modifier = Modifier.padding(horizontal = 32.dp, vertical = 8.dp))
