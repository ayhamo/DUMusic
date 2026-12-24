/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
