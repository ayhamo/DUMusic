/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.picture

import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.asImage
import coil3.decode.DecodeResult
import coil3.decode.DecodeUtils
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.util.component1
import coil3.util.component2
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import kotlin.math.roundToInt

/**
 * Shrinks a cover smoothly. Coil's own desktop decoder takes single pixels of the big picture, which leaves
 * small covers jagged.
 * Follows that decoder, Coil's SkiaImageDecoder (Apache-2.0, https://github.com/coil-kt/coil), changed for
 * DUMusic, 2026: it averages the pixels.
 */
class SmoothImageDecoder(
    private val source: ImageSource,
    private val options: Options,
) : Decoder {
    override suspend fun decode(): DecodeResult {
        val bytes = source.use { it.source().readByteArray() }
        val image = Image.makeFromEncoded(bytes)
        try {
            val scale = scaleOf(image)
            val bitmap = image.drawnAt((image.width * scale).roundToInt().coerceAtLeast(1), (image.height * scale).roundToInt().coerceAtLeast(1))
            return DecodeResult(bitmap.asImage(), isSampled = bitmap.width < image.width || bitmap.height < image.height)
        } finally {
            image.close()
        }
    }

    /** The same size Coil's decoder picks for this request. */
    @OptIn(ExperimentalCoilApi::class)
    private fun scaleOf(image: Image): Double {
        val limit = options.maxBitmapSize
        val (width, height) = DecodeUtils.computeDstSize(image.width, image.height, options.size, options.scale, limit)
        val scale = DecodeUtils.computeSizeMultiplier(image.width, image.height, width, height, options.scale, limit)
        return if (options.precision == Precision.INEXACT) scale.coerceAtMost(1.0) else scale
    }

    private fun Image.drawnAt(
        toWidth: Int,
        toHeight: Int,
    ): Bitmap {
        val bitmap = Bitmap()
        check(bitmap.allocN32Pixels(toWidth, toHeight)) { "No memory for a $toWidth x $toHeight picture" }
        val canvas = Canvas(bitmap)
        try {
            canvas.drawImageRect(
                this,
                Rect.makeWH(width.toFloat(), height.toFloat()),
                Rect.makeWH(toWidth.toFloat(), toHeight.toFloat()),
                FilterMipmap(FilterMode.LINEAR, MipmapMode.NEAREST),
                null,
                false,
            )
        } finally {
            canvas.close()
        }
        return bitmap.setImmutable()
    }

    class Factory : Decoder.Factory {
        override fun create(
            result: SourceFetchResult,
            options: Options,
            imageLoader: ImageLoader,
        ): Decoder = SmoothImageDecoder(result.source, options)
    }
}
