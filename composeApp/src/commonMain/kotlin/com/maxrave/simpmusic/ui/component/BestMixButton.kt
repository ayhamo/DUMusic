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
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.simpmusic.fork.mix.TransitionSheet
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.launch
import multiplatform.network.cmptoast.ToastGravity
import multiplatform.network.cmptoast.showToast
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.best_mix
import simpmusic.composeapp.generated.resources.best_mix_too_few
import simpmusic.composeapp.generated.resources.restore_order
import simpmusic.composeapp.generated.resources.transition_open

/** Best Mix with its way back, and the next transition; there while "Mix on the beat" is on. */
@Composable
fun BestMixButton(
    modifier: Modifier = Modifier,
    handler: MediaPlayerHandler = koinInject(),
    settings: DataStoreManager = koinInject(),
) {
    val on by settings.automixV2.collectAsState(false)
    if (!on || BestMix.sorter == null) return
    var showTransition by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var sorting by remember { mutableStateOf(false) }
    val canRestore by remember(handler) { BestMix.canRestore(handler) }.collectAsState(false)
    val tooFew = stringResource(Res.string.best_mix_too_few)
    Row(modifier.padding(horizontal = 8.dp).horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { showTransition = true }) { Text(stringResource(Res.string.transition_open), style = typo().bodySmall) }
        TextButton(
            enabled = !sorting,
            onClick = {
                scope.launch {
                    sorting = true
                    try {
                        if (!BestMix.sort(handler)) showToast(tooFew, ToastGravity.Bottom)
                    } finally {
                        sorting = false
                    }
                }
            },
        ) { Text(stringResource(Res.string.best_mix), style = typo().bodySmall) }
        if (canRestore) {
            TextButton(enabled = !sorting, onClick = { scope.launch { BestMix.restore(handler) } }) {
                Text(stringResource(Res.string.restore_order), style = typo().bodySmall)
            }
        }
    }
    if (showTransition) TransitionSheet(onDismiss = { showTransition = false })
}
