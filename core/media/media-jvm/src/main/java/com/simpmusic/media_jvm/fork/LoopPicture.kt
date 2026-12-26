/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork

import com.maxrave.domain.fork.ClipFraming
import com.simpmusic.media_jvm.mpv.MpvPlayer
import java.io.File
import java.net.URI

/** mpv takes a plain path for a loop on disk. */
fun localPath(url: String): String =
    if (ClipFraming.of(url) == null) url else File(URI(ClipFraming.withoutFraming(url))).path

/** Keeps a loop's picture filling a box of this size without its black bars. Runs until cancelled. */
suspend fun MpvPlayer.fill(
    framing: ClipFraming,
    width: Int,
    height: Int,
) {
    if (width <= 0 || height <= 0) return
    videoFrames?.aspectRatio?.collect { ratio ->
        if (ratio == null || ratio <= 0f) return@collect
        val placement = framing.mpv(ratio, 1f, width.toFloat(), height.toFloat())
        setPlacement(placement.scale.toDouble(), placement.panX.toDouble(), placement.panY.toDouble())
    }
}
