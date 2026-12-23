/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import com.maxrave.fork.canvas.GreyPicture
import com.maxrave.fork.canvas.PictureReader
import com.maxrave.fork.canvas.PictureReader.Companion.GRID_HEIGHT
import com.maxrave.fork.canvas.PictureReader.Companion.GRID_WIDTH
import com.maxrave.fork.canvas.brightness
import com.simpmusic.media_jvm.mpv.MpvFrameReader
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import java.io.File

/** Skia reads the pictures (ImageIO knows no WebP) and mpv the frames of a loop. */
internal object DesktopPictureReader : PictureReader {
    override fun picture(bytes: ByteArray): GreyPicture? =
        runCatching {
            Image.makeFromEncoded(bytes).use { image ->
                Bitmap.makeFromImage(image).use { bitmap ->
                    val width = bitmap.width
                    GreyPicture(width, bitmap.height, IntArray(width * bitmap.height) { brightness(bitmap.getColor(it % width, it / width)) })
                }
            }
        }.getOrNull()

    override fun frames(file: File): List<IntArray> =
        MpvFrameReader.read(file, GRID_WIDTH, GRID_HEIGHT).map { frame -> IntArray(frame.size) { brightness(frame[it]) } }
}
