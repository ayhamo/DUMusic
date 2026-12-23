/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
