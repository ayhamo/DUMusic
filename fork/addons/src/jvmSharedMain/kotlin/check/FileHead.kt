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

/** Reads an audio file's first bytes for what it really is. */
internal object FileHead {
    fun read(raw: ByteArray): HeadRead = try {
        sniff(Bytes(raw))
    } catch (e: IndexOutOfBoundsException) {
        HeadRead.Unknown
    }

    private fun sniff(b: Bytes): HeadRead {
        if (b.tag(0, 3) == "ID3") return afterId3(b)
        if (b.tag(0) == "fLaC") return known(flac(b, 8))
        if (Mp4Head.isMp4(b)) return Mp4Head.read(b)
        if (b.tag(0) == "RIFF") {
            return when (b.tag(8)) {
                "WAVE" -> known(wav(b))
                "AVI " -> known(FileInfo(video = true))
                else -> HeadRead.Unknown
            }
        }
        if (b.tag(0) == "FORM" && b.tag(8).startsWith("AIF")) return known(aiff(b))
        if (b.tag(0) == "OggS") return ogg(b)
        if (b.u32(0) == 0x1A45DFA3L) return webm(b)
        if (b.u16(0) == 0x0B77) return known(FileInfo(codec = if (b.u8(5) shr 3 > 10) "ec-3" else "ac-3"))
        MpegAudio.read(b)?.let { return known(it) }
        return when (ManifestSniff.start(b.raw).firstOrNull()) {
            '<', '{' -> HeadRead.NotAudio("a web page or message, not a file")
            else -> HeadRead.Unknown
        }
    }

    private fun known(info: FileInfo) = HeadRead.Known(info)

    /** An ID3 tag can hold a cover of some MB, and stands before MP3, AAC and sometimes FLAC. */
    private fun afterId3(b: Bytes): HeadRead {
        val length = (6..9).fold(0) { sum, i -> (sum shl 7) or (b.u8(i) and 0x7f) }
        val end = 10 + length + if (b.u8(5) and 0x10 != 0) 10 else 0
        if (end + 64 > b.size) return HeadRead.Further(end.toLong())
        return when (val rest = sniff(Bytes(b.raw.copyOfRange(end, b.size)))) {
            is HeadRead.Further -> HeadRead.Further(end + rest.offset)
            else -> rest
        }
    }

    /** STREAMINFO's body at [at]. */
    fun flac(b: Bytes, at: Int): FileInfo {
        val packed = b.u64(at + 10)
        val rate = (packed ushr 44).toInt()
        val samples = packed and 0xFFFFFFFFFL
        return FileInfo(
            codec = "flac",
            durationSec = if (rate > 0 && samples > 0) samples.toDouble() / rate else null,
            bitDepth = ((packed ushr 36) and 0x1f).toInt() + 1,
            sampleRate = rate.takeIf { it > 0 },
            channels = ((packed ushr 41) and 0x7).toInt() + 1,
        )
    }

    private fun wav(b: Bytes): FileInfo {
        var info = FileInfo(codec = "wav")
        var bytesPerSec = 0L
        var at = 12
        while (at + 8 <= b.size) {
            val length = b.le32(at + 4)
            when (b.tag(at)) {
                "fmt " -> {
                    val kind = b.le16(at + 8)
                    bytesPerSec = b.le32(at + 16)
                    info = info.copy(
                        // 1 PCM, 3 float, 0xFFFE extensible; anything else is a compressed format in a WAV.
                        codec = if (kind == 1 || kind == 3 || kind == 0xFFFE) "wav" else "mpeg",
                        channels = b.le16(at + 10),
                        sampleRate = b.le32(at + 12).toInt(),
                        bitDepth = b.le16(at + 22).takeIf { it > 0 },
                    )
                }
                "data" -> return info.copy(durationSec = if (bytesPerSec > 0 && length in 1 until 0xFFFFFFFFL) length.toDouble() / bytesPerSec else null)
            }
            if (length > b.size) break
            at += 8 + length.toInt() + (length and 1).toInt()
        }
        return info
    }

    private fun aiff(b: Bytes): FileInfo {
        var at = 12
        while (at + 8 <= b.size) {
            val length = b.u32(at + 4)
            if (b.tag(at) == "COMM") {
                // The rate is an 80-bit float: exponent, then a 64-bit mantissa.
                val rate = b.u32(at + 18) ushr (31 - ((b.u16(at + 16) and 0x7fff) - 16383)).coerceIn(0, 63)
                return FileInfo("aiff", false, if (rate > 0) b.u32(at + 10).toDouble() / rate else null, b.u16(at + 14), rate.toInt(), b.u16(at + 8))
            }
            if (length > b.size) break
            at += 8 + length.toInt() + (length and 1).toInt()
        }
        return FileInfo(codec = "aiff")
    }

    private fun ogg(b: Bytes): HeadRead {
        val at = 27 + b.u8(26)
        return when {
            b.tag(at, 8) == "OpusHead" -> known(FileInfo(codec = "opus", sampleRate = 48_000, channels = b.u8(at + 9)))
            b.tag(at + 1, 6) == "vorbis" -> known(FileInfo(codec = "vorbis", channels = b.u8(at + 11), sampleRate = b.le32(at + 12).toInt()))
            b.tag(at + 1) == "FLAC" -> known(flac(b, at + 17))
            b.tag(at + 1, 6) == "theora" -> known(FileInfo(video = true))
            else -> HeadRead.Unknown
        }
    }

    private fun webm(b: Bytes): HeadRead {
        val text = b.tag(0, b.size)
        val codec = Regex("A_(OPUS|VORBIS|FLAC|AAC|MPEG/L3|ALAC|PCM|AC3|EAC3)").find(text)?.groupValues?.get(1)
        val video = Regex("V_(VP8|VP9|AV1|MPEG|MS)").containsMatchIn(text)
        if (codec == null && !video) return HeadRead.Unknown
        return known(FileInfo(codec = codec?.lowercase()?.replace("mpeg/l3", "mp3")?.replace("eac3", "ec-3")?.replace("ac3", "ac-3"), video = video))
    }
}
