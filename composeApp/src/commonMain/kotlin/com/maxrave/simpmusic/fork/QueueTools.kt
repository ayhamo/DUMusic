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
