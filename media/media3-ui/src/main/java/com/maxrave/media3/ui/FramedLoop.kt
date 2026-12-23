/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import com.maxrave.domain.data.model.ui.ScreenSizeInfo
import com.maxrave.domain.fork.ClipFraming
import kotlin.math.roundToInt

/**
 * Sizes and moves a loop's surface so the picture fills the space without its black bars. A screen that leaves the
 * width or height open (the full-height players do) gets the screen's own.
 */
internal fun Modifier.framedLoop(
    framing: ClipFraming,
    videoSize: Size?,
    screen: ScreenSizeInfo,
): Modifier =
    layout { surface, constraints ->
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else screen.wPX
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else screen.hPX
        val video = videoSize?.takeIf { it.width > 0 && it.height > 0 } ?: Size(16f, 9f)
        val place = framing.place(video.width, video.height, width.toFloat(), height.toFloat())
        val placeable = surface.measure(Constraints.fixed(place.width.roundToInt(), place.height.roundToInt()))
        layout(width, height) { placeable.place(place.left.roundToInt(), place.top.roundToInt()) }
    }
