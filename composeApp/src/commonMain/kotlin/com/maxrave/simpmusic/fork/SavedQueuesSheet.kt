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

package com.maxrave.simpmusic.fork

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.data.entities.SavedQueueEntity
import com.maxrave.domain.fork.SavedQueues
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.simpmusic.extension.formatDuration
import com.maxrave.simpmusic.ui.component.EndOfModalBottomSheet
import com.maxrave.simpmusic.ui.component.SheetHandle
import com.maxrave.simpmusic.ui.component.SheetSurface
import com.maxrave.simpmusic.ui.icon.Delete
import com.maxrave.simpmusic.ui.icon.SimpIcons
import com.maxrave.simpmusic.ui.theme.typo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.delete
import simpmusic.composeapp.generated.resources.fork_save_queue
import simpmusic.composeapp.generated.resources.fork_saved_queue_place
import simpmusic.composeapp.generated.resources.fork_saved_queues
import simpmusic.composeapp.generated.resources.fork_saved_queues_description

/** The queues put aside. A tap plays one from the second it was left at. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SavedQueuesSheet(
    onDismiss: () -> Unit,
    savedQueues: SavedQueues = koinInject(),
    handler: MediaPlayerHandler = koinInject(),
) {
    val queues by savedQueues.all.collectAsStateWithLifecycle(initialValue = emptyList())
    val playing by handler.queueData.collectAsStateWithLifecycle()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        contentColor = Color.Transparent,
        dragHandle = null,
        scrimColor = Color.Black.copy(alpha = .5f),
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        SheetSurface(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column {
                SheetHandle()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(Res.string.fork_saved_queues), style = typo().titleMedium)
                        Text(stringResource(Res.string.fork_saved_queues_description), style = typo().bodySmall)
                    }
                    TextButton(
                        onClick = savedQueues::saveCurrent,
                        enabled = !playing?.data?.listTracks.isNullOrEmpty(),
                    ) { Text(stringResource(Res.string.fork_save_queue)) }
                }
                LazyColumn {
                    items(queues, key = { it.id }) { queue ->
                        SavedQueueRow(
                            queue = queue,
                            onPlay = {
                                savedQueues.play(queue)
                                onDismiss()
                            },
                            onDelete = { savedQueues.delete(queue) },
                        )
                    }
                    item { EndOfModalBottomSheet() }
                }
            }
        }
    }
}

@Composable
private fun SavedQueueRow(
    queue: SavedQueueEntity,
    onPlay: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onPlay).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(queue.name, style = typo().titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(Res.string.fork_saved_queue_place, queue.trackIndex + 1, queue.listTrack.size, formatDuration(queue.positionMs)),
                style = typo().bodySmall,
            )
        }
        IconButton(onClick = onDelete) {
            Icon(SimpIcons.Delete, contentDescription = stringResource(Res.string.delete), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
