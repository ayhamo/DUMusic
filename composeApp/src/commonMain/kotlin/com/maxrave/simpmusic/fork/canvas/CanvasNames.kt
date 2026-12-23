/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
