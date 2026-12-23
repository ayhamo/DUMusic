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
package com.maxrave.fork.canvas

import java.io.File

/** Brightness 0..255, row by row. */
class GreyPicture(
    val width: Int,
    val height: Int,
    val values: IntArray,
)

/** What only the platform can do for the loop search. */
interface PictureReader {
    /** A JPEG or WebP picture, or null when it can't be read. */
    fun picture(bytes: ByteArray): GreyPicture?

    /** Every frame of a small MP4 in the order shown, each averaged to [GRID_WIDTH] x [GRID_HEIGHT]. Empty when it can't be read. */
    fun frames(file: File): List<IntArray>

    companion object {
        const val GRID_WIDTH = W
        const val GRID_HEIGHT = H
    }
}

/** An RGB pixel's brightness, 0..255. */
fun brightness(rgb: Int): Int = ((rgb shr 16 and 0xFF) * 3 + (rgb shr 8 and 0xFF) * 6 + (rgb and 0xFF)) / 10
