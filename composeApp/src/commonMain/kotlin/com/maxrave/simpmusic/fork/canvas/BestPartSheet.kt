/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.extension.formatDuration
import com.maxrave.simpmusic.ui.component.ActionButton
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.icon.Forward5
import com.maxrave.simpmusic.ui.icon.PlayArrow
import com.maxrave.simpmusic.ui.icon.Replay5
import com.maxrave.simpmusic.ui.icon.RestartAlt
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.best_part_forget
import simpmusic.composeapp.generated.resources.best_part_listen
import simpmusic.composeapp.generated.resources.best_part_now
import simpmusic.composeapp.generated.resources.best_part_remove
import simpmusic.composeapp.generated.resources.best_part_sheet_info
import simpmusic.composeapp.generated.resources.save
import simpmusic.composeapp.generated.resources.your_best_part

/** Sets where this song's best part begins, starting from the part it has or from where the song is. */
@Composable
internal fun BestPartSheet(
    songId: String,
    durationMs: Long,
    viewModel: SongCanvasViewModel,
    onSeek: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val part by viewModel.part.collectAsStateWithLifecycle()
    val known = part?.takeIf { it.songId == songId }
    var startMs by remember(songId) { mutableLongStateOf(known?.startMs ?: viewModel.positionMs) }
    val move = { byMs: Long -> startMs = (startMs + byMs).coerceIn(0, durationMs.coerceAtLeast(0)) }

    CanvasSheet(title = stringResource(Res.string.your_best_part), onDismiss = onDismiss) { colors ->
        Text(
            text = stringResource(Res.string.best_part_sheet_info),
            style = typo().bodySmall,
            color = colors.subtitle,
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        ) {
            IconButton(onClick = { move(-STEP_MS) }) {
                Icon(imageVector = SimpIcons.Replay5, contentDescription = "-5 s", tint = colors.content)
            }
            Text(text = formatDuration(startMs), style = typo().titleLarge, color = colors.content)
            IconButton(onClick = { move(STEP_MS) }) {
                Icon(imageVector = SimpIcons.Forward5, contentDescription = "+5 s", tint = colors.content)
            }
            TextButton(onClick = { startMs = viewModel.positionMs }) { Text(stringResource(Res.string.best_part_now)) }
        }
        Slider(
            value = if (durationMs > 0) (startMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
            onValueChange = { startMs = (it * durationMs).toLong() },
            enabled = durationMs > 0,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
        ActionButton(icon = SimpIcons.PlayArrow, text = Res.string.best_part_listen) { onSeek(startMs) }
        if (known?.own == true) {
            val forget = if (known.hasOther) Res.string.best_part_forget else Res.string.best_part_remove
            ActionButton(icon = SimpIcons.RestartAlt, text = forget) {
                viewModel.forgetPart(songId)
                onDismiss()
            }
        }
        TextButton(
            onClick = {
                viewModel.savePart(songId, startMs)
                onDismiss()
            },
            modifier = Modifier.align(Alignment.End).padding(end = 12.dp),
        ) { Text(stringResource(Res.string.save)) }
        EndOfModalBottomSheet()
    }
}

private const val STEP_MS = 5_000L
