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

import android.graphics.BitmapFactory
import android.media.Image
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File

internal object AndroidPictureReader : PictureReader {
    private const val WAIT_US = 5_000L
    private const val GIVE_UP_MS = 15_000L

    override fun picture(bytes: ByteArray): GreyPicture? {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        for (i in pixels.indices) pixels[i] = brightness(pixels[i])
        return GreyPicture(bitmap.width, bitmap.height, pixels).also { bitmap.recycle() }
    }

    override fun frames(file: File): List<IntArray> {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(file.path)
            val track =
                (0 until extractor.trackCount).firstOrNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/") }
                    ?: return emptyList()
            extractor.selectTrack(track)
            val format = extractor.getTrackFormat(track)
            decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            decoder.configure(format, null, null, 0)
            decoder.start()
            return decode(extractor, decoder)
        } finally {
            extractor.release()
            decoder?.release()
        }
    }

    private fun decode(
        extractor: MediaExtractor,
        decoder: MediaCodec,
    ): List<IntArray> {
        val frames = ArrayList<IntArray>()
        val info = MediaCodec.BufferInfo()
        val giveUpAt = System.currentTimeMillis() + GIVE_UP_MS
        var allSent = false
        while (System.currentTimeMillis() < giveUpAt) {
            if (Thread.interrupted()) throw InterruptedException()
            if (!allSent) allSent = send(extractor, decoder)
            val output = decoder.dequeueOutputBuffer(info, WAIT_US)
            if (output < 0) continue
            decoder.getOutputImage(output)?.use { frames += grid(it) }
            decoder.releaseOutputBuffer(output, false)
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
        }
        return frames
    }

    /** Hands the decoder one frame. True once there are no more. */
    private fun send(
        extractor: MediaExtractor,
        decoder: MediaCodec,
    ): Boolean {
        val input = decoder.dequeueInputBuffer(WAIT_US)
        if (input < 0) return false
        val size = decoder.getInputBuffer(input)?.let { extractor.readSampleData(it, 0) } ?: -1
        if (size < 0) {
            decoder.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            return true
        }
        decoder.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
        extractor.advance()
        return false
    }

    /** The picture's brightness plane, averaged to the judge's grid. */
    private fun grid(image: Image): IntArray {
        val plane = image.planes[0]
        val crop = image.cropRect
        val pixels = IntArray(crop.width() * crop.height())
        for (y in 0 until crop.height()) {
            val row = (crop.top + y) * plane.rowStride
            for (x in 0 until crop.width()) {
                pixels[y * crop.width() + x] = plane.buffer.get(row + (crop.left + x) * plane.pixelStride).toInt() and 0xFF
            }
        }
        return StoryboardJudge.grid(pixels, crop.width(), 0, 0, crop.width(), crop.height())
    }
}
