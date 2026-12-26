/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media_jvm_ui.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.IntSize
import com.maxrave.domain.fork.ClipFraming
import com.simpmusic.media_jvm.fork.fill
import com.simpmusic.media_jvm.mpv.MpvPlayer

/** Keeps a loop's picture filling [box] without its black bars, whatever size the window takes. */
@Composable
internal fun FramedLoop(
    framing: ClipFraming,
    player: MpvPlayer?,
    box: IntSize,
) {
    LaunchedEffect(framing, player, box) { player?.fill(framing, box.width, box.height) }
}
