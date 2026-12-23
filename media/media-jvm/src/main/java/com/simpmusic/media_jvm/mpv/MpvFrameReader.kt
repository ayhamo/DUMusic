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
package com.simpmusic.media_jvm.mpv

import com.maxrave.logger.Logger
import java.io.File
import javax.imageio.ImageIO

/**
 * Every frame of a small video file, scaled down, read through a handle of its own that shows and plays nothing: mpv
 * writes each one as a PNG and they are read back. The bundled Linux libmpv has no PNG encoder, so there it gives
 * none and the caller goes without.
 */
object MpvFrameReader {
    private const val TAG = "MpvFrameReader"
    private const val TIMEOUT_MS = 20_000L

    /** RGB pixels row by row, a list entry per frame in the order shown. Empty when the file can't be read. */
    fun read(
        file: File,
        width: Int,
        height: Int,
    ): List<IntArray> {
        val folder = File(file.path + ".frames")
        try {
            folder.mkdirs()
            if (!write(file, folder, width, height)) return emptyList()
            return folder
                .listFiles { picture -> picture.extension == "png" }
                .orEmpty()
                .sortedBy { it.name }
                .mapNotNull { ImageIO.read(it) }
                .filter { it.width == width && it.height == height }
                .map { it.getRGB(0, 0, width, height, null, 0, width) }
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun write(
        file: File,
        folder: File,
        width: Int,
        height: Int,
    ): Boolean {
        val mpv = MpvLibrary.INSTANCE ?: return false
        val handle = mpv.mpv_create() ?: return false
        try {
            val options =
                mapOf(
                    "vo" to "image",
                    "vo-image-format" to "png",
                    "vo-image-outdir" to folder.absolutePath,
                    "vo-image-png-compression" to "0",
                    "vf" to "scale=w=$width:h=$height,format=dar=$width/$height",
                    "ao" to "null",
                    "aid" to "no",
                    "sid" to "no",
                    "hwdec" to "no",
                    "untimed" to "yes",
                    "framedrop" to "no",
                    "vd-lavc-threads" to "2",
                )
            for ((name, value) in options) {
                val result = mpv.mpv_set_option_string(handle, name, value)
                if (result < 0) {
                    Logger.w(TAG, "$name: ${mpv.mpv_error_string(result)}")
                    return false
                }
            }
            // Missing from builds without Lua, where it is off anyway.
            mpv.mpv_set_option_string(handle, "ytdl", "no")
            if (mpv.mpv_initialize(handle) < 0) return false
            if (mpv.mpv_command(handle, arrayOf("loadfile", file.absolutePath, null)) < 0) return false
            val giveUpAt = System.currentTimeMillis() + TIMEOUT_MS
            while (System.currentTimeMillis() < giveUpAt) {
                if (Thread.interrupted()) throw InterruptedException()
                val event = MpvEvent(mpv.mpv_wait_event(handle, 0.25) ?: continue).apply { read() }
                when (event.event_id) {
                    MpvEventId.END_FILE -> return event.data?.let { MpvEventEndFile(it).apply { read() } }?.reason == MpvEndFileReason.EOF
                    MpvEventId.SHUTDOWN -> return false
                }
            }
            return false
        } finally {
            mpv.mpv_terminate_destroy(handle)
        }
    }
}
