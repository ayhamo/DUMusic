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
