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

import java.util.Base64

/** FLAC's metadata blocks: https://www.rfc-editor.org/rfc/rfc9639 */
internal fun readFlac(file: Window, found: TagCollector) {
    var at = 4L
    while (true) {
        val type = file.number(at, 1).toInt()
        val block = file.part(at + 4, file.number(at + 1, 3))
        when (type and 0x7f) {
            0 -> readStreamInfo(block, found)
            4 -> readVorbisComments(block, found)
            6 -> found.add(flacPicture(block))
        }
        if (type and 0x80 != 0) return
        at += 4 + block.size
    }
}

private fun readStreamInfo(block: Window, found: TagCollector) {
    val packed = block.number(10, 8) // 20 bits rate, 3 channels, 5 depth, 36 samples
    val rate = (packed ushr 44).toInt()
    found.sampleRate = rate
    found.bitDepth = ((packed ushr 36) and 0x1f).toInt() + 1
    if (rate > 0) found.durationMs = (packed and 0xfffffffffL) * 1000 / rate
}

/** `NAME=value` pairs after the name of the program that wrote them. */
internal fun readVorbisComments(block: Window, found: TagCollector) {
    var at = 4 + block.numberLittle(0, 4)
    val count = block.numberLittle(at, 4)
    at += 4
    for (i in 0 until count) {
        val length = block.numberLittle(at, 4)
        val comment = block.bytes(at + 4, length).decodeToString()
        at += 4 + length
        val name = comment.substringBefore('=', "")
        if (name.equals("METADATA_BLOCK_PICTURE", ignoreCase = true)) {
            decoded(comment.substringAfter('='))?.let { bytes -> unlessDamaged { found.add(flacPicture(Window(bytes))) } }
        } else if (name.isNotEmpty()) {
            found.add(name, comment.substringAfter('='))
        }
    }
}

private fun decoded(base64: String): ByteArray? = try {
    Base64.getMimeDecoder().decode(base64)
} catch (_: IllegalArgumentException) {
    null
}

private fun flacPicture(block: Window): Picture {
    val description = 8 + block.number(4, 4)
    val size = description + 4 + block.number(description, 4) + 16
    return Picture(isFrontCover = block.number(0, 4) == 3L) { block.bytes(size + 4, block.number(size, 4)) }
}

/** Ogg pages around Vorbis or Opus: the second packet has the comments, the last page the length. */
internal fun readOgg(file: Window, found: TagCollector) {
    val (head, comments) = firstTwoPackets(file)
    val opus = head.startsWith("OpusHead")
    val rate = when {
        opus -> 48_000
        head.startsWith("\u0001vorbis") -> Window(head).numberLittle(12, 4).toInt()
        else -> return
    }
    found.sampleRate = rate
    val skipped = if (opus) Window(head).numberLittle(10, 2) else 0
    lastPagePosition(file)?.let { if (rate > 0) found.durationMs = (it - skipped) * 1000 / rate }
    readVorbisComments(Window(comments).part(if (opus) 8 else 7), found)
}

private fun firstTwoPackets(file: Window): Pair<ByteArray, ByteArray> {
    val packets = mutableListOf<ByteArray>()
    val open = java.io.ByteArrayOutputStream()
    var at = 0L
    while (packets.size < 2) {
        if (file.latin(at, 4) != "OggS" || open.size() > Window.MAX_BYTES) throw BadTag()
        val segments = file.bytes(at + 27, file.number(at + 26, 1))
        at += 27 + segments.size
        for (segment in segments) {
            val size = segment.toInt() and 0xff
            open.write(file.bytes(at, size.toLong()))
            at += size
            if (size < 255) { // a packet ends with the first segment that isn't full
                packets += open.toByteArray()
                open.reset()
                if (packets.size == 2) break
            }
        }
    }
    return packets[0] to packets[1]
}

private fun lastPagePosition(file: Window): Long? {
    val start = (file.size - 65_536).coerceAtLeast(0)
    val tail = file.bytes(start)
    val page = String(tail, Charsets.ISO_8859_1).lastIndexOf("OggS")
    if (page < 0 || page + 14 > tail.size) return null
    return Window(tail).numberLittle(page + 6L, 8).takeIf { it > 0 }
}

internal fun ByteArray.startsWith(text: String): Boolean =
    size >= text.length && text.indices.all { this[it] == text[it].code.toByte() }
