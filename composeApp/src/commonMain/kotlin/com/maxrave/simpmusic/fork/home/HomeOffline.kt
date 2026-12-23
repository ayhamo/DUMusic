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
package com.maxrave.simpmusic.fork.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController

/**
 * Home without YouTube: the user's own shelves, and under them SimpMusic's [message].
 * Without shelves the message stands in the middle, as it always did. [top] is the height of Home's header.
 */
@Composable
fun HomeOffline(
    navController: NavController,
    top: Dp,
    message: @Composable () -> Unit,
) {
    var hasShelves by remember { mutableStateOf(false) }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .then(if (hasShelves) Modifier.padding(top = top + 8.dp, bottom = MINI_PLAYER) else Modifier),
            verticalArrangement = if (hasShelves) Arrangement.spacedBy(24.dp) else Arrangement.Center,
        ) {
            Column(Modifier.fillMaxWidth().onSizeChanged { hasShelves = it.height > 0 }) {
                HomeParts(aboveYouTube = true, side = 15.dp, navController)
                HomeParts(aboveYouTube = false, side = 15.dp, navController)
            }
            message()
        }
    }
}

/** Room for the bottom bar and the mini player. */
private val MINI_PLAYER = 150.dp
