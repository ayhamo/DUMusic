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
package org.simpmusic.fork.addons.check

/** MP3 and bare AAC (ADTS), known by their frame headers. */
internal object MpegAudio {
    private const val LOOK_AT = 4096
    private val KBPS_V1 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320)
    private val KBPS_V2 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160)
    private val RATES_V1 = intArrayOf(44_100, 48_000, 32_000)
    private val AAC_RATES = intArrayOf(96_000, 88_200, 64_000, 48_000, 44_100, 32_000, 24_000, 22_050, 16_000, 12_000, 11_025, 8_000, 7_350)

    fun read(b: Bytes): FileInfo? {
        for (at in 0 until minOf(b.size - 8, LOOK_AT)) {
            if (b.u8(at) != 0xff || b.u8(at + 1) and 0xe0 != 0xe0) continue
            (if (b.u8(at + 1) and 0xf6 == 0xf0) adts(b, at) else mp3(b, at))?.let { return it }
        }
        return null
    }

    /** Two frames in a row, or it was chance. */
    private fun follows(b: Bytes, at: Int, length: Int): Boolean =
        length > 7 && at + length + 1 < b.size && b.u8(at + length) == 0xff && b.u8(at + length + 1) == b.u8(at + 1)

    private fun adts(b: Bytes, at: Int): FileInfo? {
        val rate = AAC_RATES.getOrNull((b.u8(at + 2) shr 2) and 0xf) ?: return null
        val length = ((b.u8(at + 3) and 3) shl 11) or (b.u8(at + 4) shl 3) or (b.u8(at + 5) shr 5)
        return if (follows(b, at, length)) FileInfo(codec = "aac", sampleRate = rate) else null
    }

    private fun mp3(b: Bytes, at: Int): FileInfo? {
        val version = (b.u8(at + 1) shr 3) and 3 // 3: MPEG-1, 2: MPEG-2, 0: MPEG-2.5
        val layer3 = (b.u8(at + 1) shr 1) and 3 == 1
        val v1 = version == 3
        val kbps = (if (v1) KBPS_V1 else KBPS_V2).getOrNull(b.u8(at + 2) shr 4) ?: return null
        val base = RATES_V1.getOrNull((b.u8(at + 2) shr 2) and 3) ?: return null
        if (version == 1 || !layer3 || kbps == 0) return null
        val rate = if (v1) base else if (version == 2) base / 2 else base / 4
        val length = (if (v1) 144 else 72) * kbps * 1000 / rate + ((b.u8(at + 2) shr 1) and 1)
        if (!follows(b, at, length)) return null

        // The first frame of a VBR file (and of LAME's CBR ones) is a note with the number of frames.
        val mono = b.u8(at + 3) shr 6 == 3
        val note = at + 4 + if (v1) (if (mono) 17 else 32) else (if (mono) 9 else 17)
        val vbr = b.tag(note) == "Xing"
        val frames = if ((vbr || b.tag(note) == "Info") && b.u32(note + 4) and 1L == 1L) b.u32(note + 8) else null
        return FileInfo(
            codec = "mp3",
            durationSec = frames?.takeIf { it > 0 }?.let { it.toDouble() * (if (v1) 1152 else 576) / rate },
            sampleRate = rate,
            channels = if (mono) 1 else 2,
            kbps = kbps.takeIf { !vbr },
        )
    }
}
