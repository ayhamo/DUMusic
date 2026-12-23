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
