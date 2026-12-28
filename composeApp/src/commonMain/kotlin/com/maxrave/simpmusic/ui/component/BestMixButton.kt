/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.ui.component

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maxrave.domain.fork.BestMix
import com.maxrave.domain.fork.QueueUndo
import com.maxrave.domain.fork.automixOn
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.simpmusic.fork.mix.Said
import com.maxrave.simpmusic.fork.mix.TransitionSheet
import com.maxrave.simpmusic.fork.mix.load
import com.maxrave.simpmusic.fork.mix.restoreOrder
import com.maxrave.simpmusic.fork.mix.sortBest
import com.maxrave.simpmusic.fork.noticeDuration
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.launch
import multiplatform.network.cmptoast.ToastGravity
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.best_mix
import simpmusic.composeapp.generated.resources.restore_order
import simpmusic.composeapp.generated.resources.transition_open

/** Best Mix with its way back, and the Automix overview; there while Automix is on. */
@Composable
fun BestMixButton(
    modifier: Modifier = Modifier,
    handler: MediaPlayerHandler = koinInject(),
    settings: DataStoreManager = koinInject(),
    undo: QueueUndo = koinInject(),
) {
    val on by remember(settings) { settings.automixOn }.collectAsState(false)
    if (!on || BestMix.sorter == null) return
    var showTransition by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var sorting by remember { mutableStateOf(false) }

    /** One at a time. What it says is shown for as long as it takes to read. */
    fun order(work: suspend () -> Said?) {
        scope.launch {
            sorting = true
            try {
                val said = work()?.load() ?: return@launch
                showToast(message = said, duration = noticeDuration(said), gravity = ToastGravity.Bottom)
            } finally {
                sorting = false
            }
        }
    }
    val canRestore by remember(handler) { BestMix.canRestore(handler) }.collectAsState(false)
    Row(modifier.padding(horizontal = 8.dp).horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { showTransition = true }) { Text(stringResource(Res.string.transition_open), style = typo().bodySmall) }
        TextButton(enabled = !sorting, onClick = { order { undo.sortBest(handler) } }) {
            Text(stringResource(Res.string.best_mix), style = typo().bodySmall)
        }
        if (canRestore) {
            TextButton(enabled = !sorting, onClick = { order { undo.restoreOrder(handler).takeIf { !it.done }?.said } }) {
                Text(stringResource(Res.string.restore_order), style = typo().bodySmall)
            }
        }
    }
    if (showTransition) TransitionSheet(onDismiss = { showTransition = false })
}
