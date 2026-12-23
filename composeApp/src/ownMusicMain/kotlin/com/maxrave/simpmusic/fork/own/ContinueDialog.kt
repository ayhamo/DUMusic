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
package com.maxrave.simpmusic.fork.own

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxrave.simpmusic.ui.theme.typo
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.simpmusic.fork.ownmusic.resume.ContinueElsewhere
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.own_continue_no
import simpmusic.composeapp.generated.resources.own_continue_offer
import simpmusic.composeapp.generated.resources.own_continue_title
import simpmusic.composeapp.generated.resources.own_continue_yes

/** Looks each time the app comes to the front, and never starts anything without a tap. */
@Composable
internal fun ContinueDialog(elsewhere: ContinueElsewhere = koinInject()) {
    val offer by elsewhere.offer.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        elsewhere.start()
        scope.launch { elsewhere.look() }
    }
    val place = offer ?: return
    val song = place.songs[place.index]
    AlertDialog(
        onDismissRequest = elsewhere::refuse,
        confirmButton = {
            TextButton(onClick = elsewhere::accept) { Text(stringResource(Res.string.own_continue_yes), color = LocalContentColor.current) }
        },
        dismissButton = {
            TextButton(onClick = elsewhere::refuse) { Text(stringResource(Res.string.own_continue_no), color = LocalContentColor.current) }
        },
        title = { Text(stringResource(Res.string.own_continue_title), style = typo().titleSmall) },
        text = {
            val seconds = place.positionMs / 1000
            val time = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
            Text(stringResource(Res.string.own_continue_offer, song.title, time, place.songs.size))
        },
    )
}
