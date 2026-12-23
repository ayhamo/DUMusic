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
package org.simpmusic.fork.addons

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** Headers of real formats, built by hand, with silence of the wanted size behind them. */
internal object TestFiles {
    private fun bytes(write: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).write() }.toByteArray()

    private fun box(type: String, vararg parts: ByteArray) = bytes {
        writeInt(8 + parts.sumOf { it.size })
        writeBytes(type)
        parts.forEach { write(it) }
    }

    private fun streamInfo(seconds: Int, rate: Int, bits: Int) = bytes {
        writeShort(4096); writeShort(4096); write(ByteArray(6))
        writeLong((rate.toLong() shl 44) or (1L shl 41) or ((bits - 1).toLong() shl 36) or seconds.toLong() * rate)
        write(ByteArray(16))
    }

    fun flac(seconds: Int, rate: Int = 44_100, bits: Int = 16, size: Int = seconds * 100_000) =
        ("fLaC".toByteArray() + byteArrayOf(0x80.toByte(), 0, 0, 34) + streamInfo(seconds, rate, bits)).let { it + ByteArray(maxOf(0, size - it.size)) }

    /** MPEG-1 layer III, 320 kbps, 44.1 kHz: 1044 bytes a frame. */
    fun mp3(seconds: Int): ByteArray {
        val frame = ByteArray(1044).also { byteArrayOf(-1, 0xFB.toByte(), 0xE0.toByte(), 0).copyInto(it) }
        val first = frame.copyOf().also {
            bytes { writeBytes("Info"); writeInt(1); writeInt(seconds * 44_100 / 1152) }.copyInto(it, 36)
        }
        return first + ByteArray(frame.size * 3) { frame[it % frame.size] } + ByteArray(seconds * 40_000)
    }

    fun id3(coverBytes: Int, rest: ByteArray) =
        "ID3".toByteArray() + byteArrayOf(4, 0, 0) + ByteArray(4) { (coverBytes shr (7 * (3 - it)) and 0x7f).toByte() } + ByteArray(coverBytes) + rest

    private fun track(kind: String, entry: String, seconds: Int, own: ByteArray = ByteArray(0)) = box(
        "trak",
        box(
            "mdia",
            box("mdhd", bytes { writeInt(0); writeInt(0); writeInt(0); writeInt(44_100); writeInt(seconds * 44_100); writeInt(0) }),
            box("hdlr", bytes { writeInt(0); writeInt(0); writeBytes(kind); write(ByteArray(13)) }),
            box("minf", box("stbl", box("stsd", bytes { writeInt(0); writeInt(1) }, box(entry, bytes {
                write(ByteArray(16)); writeShort(2); writeShort(16); writeInt(0); writeInt(44_100 shl 16)
            }, own)))),
        ),
    )

    fun alacBox() = box("alac", bytes {
        writeInt(0); writeInt(4096); write(byteArrayOf(0, 24, 40, 10, 14, 2)); writeShort(255); writeInt(0); writeInt(0); writeInt(96_000)
    })

    /** @param moovLast the way files are written that were not made for streaming. */
    fun mp4(entry: String, seconds: Int, video: Boolean = false, moovLast: Boolean = false, own: ByteArray = ByteArray(0), size: Int = seconds * 40_000): ByteArray {
        val tracks = listOfNotNull(if (video) track("vide", "avc1", seconds) else null, track("soun", entry, seconds, own))
        val moov = box("moov", box("mvhd", bytes { writeInt(0); writeInt(0); writeInt(0); writeInt(1000); writeInt(seconds * 1000); write(ByteArray(80)) }), *tracks.toTypedArray())
        val head = box("ftyp", "M4A ".toByteArray(), ByteArray(4))
        val sound = box("mdat", ByteArray(size))
        return if (moovLast) head + sound + moov else head + moov + sound
    }
}
