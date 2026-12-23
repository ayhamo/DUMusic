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

/** MP4/M4A: its `moov` box, at the start or after the audio. */
internal object Mp4Head {
    private val FIRST_BOXES = setOf("ftyp", "moov", "mdat", "free", "skip", "wide", "styp")
    private val PICTURES = setOf("jpeg", "png ", "mjpa", "mjpb")

    private class Box(val type: String, val from: Int, val to: Int)

    fun isMp4(b: Bytes) = b.tag(4) in FIRST_BOXES

    fun read(b: Bytes): HeadRead {
        var at = 0L
        while (at + 16 <= b.size) {
            val i = at.toInt()
            val length = when (val short = b.u32(i)) {
                0L -> return HeadRead.Unknown // to the end of the file, and no moov seen
                1L -> b.u64(i + 8)
                else -> short
            }
            if (length < 8) return HeadRead.Unknown
            if (b.tag(i + 4) == "moov") return HeadRead.Known(moov(b, i + 8, minOf(at + length, b.size.toLong()).toInt()))
            at += length
        }
        return if (at > 0) HeadRead.Further(at) else HeadRead.Unknown
    }

    /** The boxes inside, the last one cut where the bytes end. */
    private fun boxes(b: Bytes, from: Int, to: Int): List<Box> {
        val out = mutableListOf<Box>()
        var at = from
        while (at + 8 <= to) {
            val length = b.u32(at)
            if (length < 8) break
            val end = minOf(at + length, to.toLong()).toInt()
            out += Box(b.tag(at + 4), at + 8, end)
            at = end
        }
        return out
    }

    private fun Bytes.inside(box: Box?, type: String) = box?.let { boxes(this, it.from, it.to).firstOrNull { b -> b.type == type } }

    private fun moov(b: Bytes, from: Int, to: Int): FileInfo {
        val top = boxes(b, from, to)
        val whole = top.firstOrNull { it.type == "mvhd" }?.let { seconds(b, it) } ?: fragmented(b, top)
        var audio: FileInfo? = null
        var video = false
        for (trak in top.filter { it.type == "trak" }) {
            val mdia = b.inside(trak, "mdia") ?: continue
            val kind = b.inside(mdia, "hdlr")?.let { b.tag(it.from + 8) }
            val entry = b.inside(b.inside(b.inside(mdia, "minf"), "stbl"), "stsd")?.let { boxes(b, it.from + 8, it.to).firstOrNull() }
            when (kind) {
                "vide" -> if (entry?.type !in PICTURES) video = true
                "soun" -> if (audio == null && entry != null) audio = sound(b, entry).copy(durationSec = b.inside(mdia, "mdhd")?.let { seconds(b, it) })
            }
        }
        return (audio ?: FileInfo()).let { it.copy(video = video, durationSec = it.durationSec ?: whole) }
    }

    /** `mvhd` and `mdhd` begin alike. A length of 0 is a fragmented file's "see elsewhere". */
    private fun seconds(b: Bytes, box: Box): Double? {
        val long = b.u8(box.from) == 1
        val scale = b.u32(box.from + if (long) 20 else 12)
        val length = if (long) b.u64(box.from + 24) else b.u32(box.from + 16).takeIf { it != 0xFFFFFFFFL } ?: 0L
        return if (scale > 0 && length > 0) length.toDouble() / scale else null
    }

    private fun fragmented(b: Bytes, top: List<Box>): Double? {
        val mehd = b.inside(top.firstOrNull { it.type == "mvex" }, "mehd") ?: return null
        val scale = top.firstOrNull { it.type == "mvhd" }?.let { b.u32(it.from + if (b.u8(it.from) == 1) 20 else 12) } ?: return null
        val length = if (b.u8(mehd.from) == 1) b.u64(mehd.from + 4) else b.u32(mehd.from + 4)
        return if (scale > 0 && length > 0) length.toDouble() / scale else null
    }

    private fun sound(b: Bytes, entry: Box): FileInfo {
        val at = entry.from
        val plain = FileInfo(
            codec = entry.type.trim().lowercase().let { if (it == "mp4a") "aac" else if (it == ".mp3") "mp3" else it },
            channels = b.u16(at + 16),
            sampleRate = (b.u32(at + 24) ushr 16).toInt().takeIf { it > 0 },
        )
        // The plain fields can't hold 96 kHz; the codec's own box can.
        val own = boxes(b, at + 28, entry.to)
        return when (plain.codec) {
            "flac" -> own.firstOrNull { it.type == "dfLa" }?.let { FileHead.flac(b, it.from + 8) } ?: plain
            "alac" -> own.firstOrNull { it.type == "alac" }?.let {
                plain.copy(bitDepth = b.u8(it.from + 9), channels = b.u8(it.from + 13), sampleRate = b.u32(it.from + 24).toInt())
            } ?: plain
            else -> plain
        }
    }
}
