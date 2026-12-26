/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.fork.canvas.PictureReader.Companion.GRID_HEIGHT
import com.maxrave.fork.canvas.PictureReader.Companion.GRID_WIDTH
import com.simpmusic.media_jvm.mpv.MpvFrameReader
import java.io.File
import javax.imageio.ImageIO

/** Java reads the storyboards, which YouTube sends as JPEG, and mpv the frames of a loop. */
internal object DesktopPictureReader : PictureReader {
    override fun picture(bytes: ByteArray): GreyPicture? =
        runCatching { ImageIO.read(bytes.inputStream()) }.getOrNull()?.let { image ->
            val width = image.width
            val colors = image.getRGB(0, 0, width, image.height, null, 0, width)
            GreyPicture(width, image.height, IntArray(colors.size) { brightness(colors[it]) })
        }

    override fun frames(file: File): List<IntArray> =
        MpvFrameReader.read(file, GRID_WIDTH, GRID_HEIGHT).map { frame -> IntArray(frame.size) { brightness(frame[it]) } }
}
