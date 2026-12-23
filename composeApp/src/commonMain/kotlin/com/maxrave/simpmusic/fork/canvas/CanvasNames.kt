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

import androidx.compose.runtime.Composable
import com.maxrave.fork.canvas.CanvasSource
import org.jetbrains.compose.resources.stringResource
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.canvas_source_apple
import simpmusic.composeapp.generated.resources.canvas_source_video
import simpmusic.composeapp.generated.resources.canvas_source_spotify

@Composable
internal fun CanvasSource.label(): String =
    stringResource(
        when (this) {
            CanvasSource.MUSIC_VIDEO -> Res.string.canvas_source_video
            CanvasSource.APPLE -> Res.string.canvas_source_apple
            CanvasSource.SPOTIFY -> Res.string.canvas_source_spotify
        },
    )
