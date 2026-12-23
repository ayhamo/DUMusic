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
package com.maxrave.media_jvm_ui.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.IntSize
import com.maxrave.domain.fork.ClipFraming
import com.simpmusic.media_jvm.mpv.MpvPlayer
import com.simpmusic.media_jvm.mpv.MpvVideoFrameSource
import java.io.File
import java.net.URI

/** Keeps a loop's picture filling [box] without its black bars, whatever size the window takes. */
@Composable
internal fun FramedLoop(
    framing: ClipFraming,
    player: MpvPlayer?,
    source: MpvVideoFrameSource?,
    box: IntSize,
) {
    LaunchedEffect(framing, player, source, box) {
        if (player == null || source == null || box.width <= 0 || box.height <= 0) return@LaunchedEffect
        source.aspectRatio.collect { ratio ->
            if (ratio == null || ratio <= 0f) return@collect
            val placement = framing.mpv(ratio, 1f, box.width.toFloat(), box.height.toFloat())
            player.setPlacement(placement.scale.toDouble(), placement.panX.toDouble(), placement.panY.toDouble())
        }
    }
}

/** mpv takes a plain path for a loop on disk. */
internal fun localPath(url: String): String =
    if (ClipFraming.of(url) == null) url else File(URI(ClipFraming.withoutFraming(url))).path
