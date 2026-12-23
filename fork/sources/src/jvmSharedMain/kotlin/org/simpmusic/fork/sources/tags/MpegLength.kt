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
package org.simpmusic.fork.sources.tags

private val RATES = intArrayOf(44_100, 48_000, 32_000)
private val KBPS_1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
private val KBPS_2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)

/**
 * An MP3's length from its first frame after [audio]: the frame count that encoders write there for a
 * changing bitrate, else the file's size at that frame's bitrate.
 */
internal fun readMpegLength(file: Window, audio: Long, found: TagCollector) {
    if (audio >= file.size) return
    val head = file.bytesUpTo(audio, 64 * 1024)
    val at = (0..head.size - 4).firstOrNull { Mp3Frame.at(head, it) != null } ?: return
    val frame = Mp3Frame.at(head, at) ?: return
    found.sampleRate = frame.rate
    val counted = frame.countedFrames(head, at)
    found.durationMs = if (counted != null) {
        counted * frame.samples * 1000 / frame.rate
    } else {
        (file.size - audio - at) * 8 / frame.kbps
    }
}

private class Mp3Frame(val rate: Int, val kbps: Int, val samples: Int, private val sideInfo: Int) {
    fun countedFrames(bytes: ByteArray, at: Int): Long? {
        val info = at + 4 + sideInfo
        if (info + 12 > bytes.size) return null
        val name = String(bytes, info, 4, Charsets.ISO_8859_1)
        val window = Window(bytes)
        if (name != "Xing" && name != "Info" || window.number(info + 4L, 4) and 1 == 0L) return null
        return window.number(info + 8L, 4).takeIf { it > 0 }
    }

    companion object {
        /** The layer III frame header at [at], or null when that is something else (an AAC file, padding). */
        fun at(bytes: ByteArray, at: Int): Mp3Frame? {
            if (bytes[at] != 0xff.toByte()) return null
            val b1 = bytes[at + 1].toInt() and 0xff
            val b2 = bytes[at + 2].toInt() and 0xff
            val version = (b1 shr 3) and 3 // 3 is MPEG 1, 2 is MPEG 2, 0 is MPEG 2.5
            val bitRate = b2 shr 4
            val rate = (b2 shr 2) and 3
            if (b1 < 0xe0 || version == 1 || (b1 shr 1) and 3 != 1 || bitRate !in 1..14 || rate == 3) return null
            val first = version == 3
            val mono = (bytes[at + 3].toInt() and 0xff) shr 6 == 3
            return Mp3Frame(
                rate = RATES[rate] / when (version) { 3 -> 1; 2 -> 2; else -> 4 },
                kbps = (if (first) KBPS_1 else KBPS_2)[bitRate],
                samples = if (first) 1152 else 576,
                sideInfo = if (first) (if (mono) 17 else 32) else (if (mono) 9 else 17),
            )
        }
    }
}
