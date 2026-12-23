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
package com.maxrave.domain.fork

import kotlin.math.max
import kotlin.math.min

/**
 * How a loop cut from a music video sits in the player: the black bars baked into it (shares of the frame) are kept
 * out of view, and [cropX] says which part of the picture's width stays (0 left, 0.5 centre, 1 right).
 * It travels as the fragment of the loop's own file URL, so no screen in between has to know about it.
 */
data class ClipFraming(
    val cropX: Float = 0.5f,
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 0f,
    val bottom: Float = 0f,
) {
    /** Where the whole clip is drawn, in pixels of the box it fills. */
    data class Place(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float,
    )

    /** Fills a [boxWidth] x [boxHeight] box with the picture inside the bars. */
    fun place(
        clipWidth: Float,
        clipHeight: Float,
        boxWidth: Float,
        boxHeight: Float,
    ): Place {
        val pictureWidth = clipWidth * (1 - left - right)
        val pictureHeight = clipHeight * (1 - top - bottom)
        val scale = max(boxWidth / pictureWidth, boxHeight / pictureHeight)
        return Place(
            left = -left * clipWidth * scale - (pictureWidth * scale - boxWidth) * cropX,
            top = -top * clipHeight * scale - (pictureHeight * scale - boxHeight) * 0.5f,
            width = clipWidth * scale,
            height = clipHeight * scale,
        )
    }

    /** The same place as mpv takes it: the scale over a clip that just fits, and the shift in clip sizes. */
    fun mpv(
        clipWidth: Float,
        clipHeight: Float,
        boxWidth: Float,
        boxHeight: Float,
    ): Mpv {
        val place = place(clipWidth, clipHeight, boxWidth, boxHeight)
        val fits = min(boxWidth / clipWidth, boxHeight / clipHeight)
        return Mpv(
            scale = place.width / (clipWidth * fits),
            panX = (place.left + place.width / 2 - boxWidth / 2) / place.width,
            panY = (place.top + place.height / 2 - boxHeight / 2) / place.height,
        )
    }

    data class Mpv(
        val scale: Float,
        val panX: Float,
        val panY: Float,
    )

    fun fragment(): String = PREFIX + listOf(cropX, left, top, right, bottom).joinToString(",")

    companion object {
        private const val PREFIX = "#loop="

        /** The framing in [url], or null when it is not one of our loops. */
        fun of(url: String): ClipFraming? {
            val at = url.lastIndexOf(PREFIX).takeIf { it >= 0 } ?: return null
            val numbers = url.substring(at + PREFIX.length).split(',').mapNotNull { it.toFloatOrNull() }
            if (numbers.size != 5 || numbers.any { it !in 0f..1f }) return null
            if (numbers[1] + numbers[3] > 0.9f || numbers[2] + numbers[4] > 0.9f) return null
            return ClipFraming(numbers[0], numbers[1], numbers[2], numbers[3], numbers[4])
        }

        fun withoutFraming(url: String): String = url.substringBeforeLast(PREFIX)
    }
}
