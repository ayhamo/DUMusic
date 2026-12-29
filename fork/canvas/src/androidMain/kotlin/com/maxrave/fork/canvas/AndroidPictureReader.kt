/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
        var pixels = IntArray(0)
        val giveUpAt = System.currentTimeMillis() + GIVE_UP_MS
        var allSent = false
        while (System.currentTimeMillis() < giveUpAt) {
            if (Thread.interrupted()) throw InterruptedException()
            if (!allSent) allSent = send(extractor, decoder)
            val output = decoder.dequeueOutputBuffer(info, WAIT_US)
            if (output < 0) continue
            decoder.getOutputImage(output)?.use { image ->
                val size = image.cropRect.let { it.width() * it.height() }
                if (pixels.size != size) pixels = IntArray(size)
                frames += grid(image, pixels)
            }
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

    /** The picture's brightness plane, averaged to the judge's grid. [pixels] is room for the picture, used again for each. */
    private fun grid(
        image: Image,
        pixels: IntArray,
    ): IntArray {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val crop = image.cropRect
        val left = crop.left
        val top = crop.top
        val width = crop.width()
        val height = crop.height()
        for (y in 0 until height) {
            var at = (top + y) * rowStride + left * pixelStride
            val row = y * width
            for (x in 0 until width) {
                pixels[row + x] = buffer.get(at).toInt() and 0xFF
                at += pixelStride
            }
        }
        return StoryboardJudge.grid(pixels, width, 0, 0, width, height)
    }
}
