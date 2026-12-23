/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.domain.fork.QueueUndo
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.fork_saved_queues
import simpmusic.composeapp.generated.resources.fork_undo

/** The row above the queue, the same in every player style. */
@Composable
fun QueueTools(
    modifier: Modifier = Modifier,
    queueUndo: QueueUndo = koinInject(),
) {
    val canUndo by queueUndo.available.collectAsStateWithLifecycle(initialValue = false)
    var showSaved by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth()) {
        if (canUndo) TextButton(onClick = queueUndo::undo) { Text(stringResource(Res.string.fork_undo)) }
        TextButton(onClick = { showSaved = true }) { Text(stringResource(Res.string.fork_saved_queues)) }
    }
    if (showSaved) SavedQueuesSheet(onDismiss = { showSaved = false })
}
