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

import java.io.ByteArrayOutputStream

/** MP3 and AAC files: an ID3v2 tag in front, else the old ID3v1 at the end. */
internal fun readMpeg(file: Window, found: TagCollector) {
    val tagged = file.latin(0, 3) == "ID3"
    val audio = if (tagged) readId3(file, found) else 0
    readMpegLength(file, audio, found)
    if (!tagged) readId3v1(file, found)
}

/**
 * The tag at the start of [file] (versions 2.2 to 2.4): https://id3.org/id3v2.4.0-structure
 * Gives where the audio begins.
 */
internal fun readId3(file: Window, found: TagCollector): Long {
    val version = file.number(3, 1).toInt()
    val flags = file.number(5, 1).toInt()
    val size = file.syncSafe(6)
    val end = 10 + size + if (flags and 0x10 != 0) 10 else 0
    if (version !in 2..4) return end
    val stored = file.part(10, minOf(size, file.size - 10))
    // Before 2.4 the whole tag may have a 0 put after every FF, which has to go before anything can be read.
    val tag = if (flags and 0x80 != 0 && version < 4) Window(stored.bytes().withoutSyncZeros()) else stored
    var at = 0L
    if (flags and 0x40 != 0 && version > 2) at = if (version == 4) tag.syncSafe(0) else 4 + tag.number(0, 4)
    try {
        while (true) at = readFrame(tag, at, version, found) ?: break
    } catch (_: BadTag) {
        // The frames before it are fine, and so is the audio after the tag.
    }
    return end
}

/** One frame; gives where the next begins, null when there are no more. */
private fun readFrame(tag: Window, at: Long, version: Int, found: TagCollector): Long? {
    val header = if (version == 2) 6 else 10
    if (at + header > tag.size || tag.number(at, 1) == 0L) return null
    val id = tag.latin(at, if (version == 2) 3 else 4)
    val size = when (version) {
        2 -> tag.number(at + 3, 3)
        3 -> tag.number(at + 4, 4)
        else -> frameSize24(tag, at)
    }
    val flags = if (version == 2) 0 else tag.number(at + 9, 1).toInt()
    val body = tag.part(at + header, size)
    unlessDamaged { plainBody(body, flags, version)?.let { readFrameBody(id, it, found) } }
    return at + header + size
}

/** 2.4 writes sizes with 7 bits a byte, but old iTunes used all 8. The one after which a frame or the end follows is right. */
private fun frameSize24(tag: Window, at: Long): Long {
    val proper = tag.syncSafe(at + 4)
    val plain = tag.number(at + 4, 4)
    fun fits(size: Long): Boolean {
        val next = at + 10 + size
        if (next + 4 > tag.size) return next <= tag.size
        val id = tag.bytes(next, 4)
        return id[0] == 0.toByte() || id.all { it in 'A'.code..'Z'.code || it in '0'.code..'9'.code }
    }
    return if (proper != plain && !fits(proper) && fits(plain)) plain else proper
}

/** [body] without what its flags say was done to it; null when it is compressed or encrypted. */
private fun plainBody(body: Window, flags: Int, version: Int): Window? {
    if (version < 4) return body.takeIf { flags and 0xC0 == 0 }
    if (flags and 0x0C != 0) return null
    val content = if (flags and 0x01 != 0) body.part(4) else body // a second size in front
    return if (flags and 0x02 != 0) Window(content.bytes().withoutSyncZeros()) else content
}

private fun readFrameBody(id: String, body: Window, found: TagCollector) {
    when (id) {
        "APIC", "PIC" -> found.add(id3Picture(body, short = id == "PIC"))
        "USLT", "ULT" -> texts(body, skip = 3).getOrNull(1)?.let { found.add("LYRICS", it) }
        "TXXX", "TXX" -> texts(body).let { if (it.size > 1) found.add(it[0], it.drop(1).joinToString("\u0000")) }
        else -> FIELDS[id]?.let { name -> texts(body).forEach { found.add(name, it) } }
    }
}

/** The zero-ended texts after the encoding byte and [skip] more bytes (a language). */
private fun texts(body: Window, skip: Int = 0): List<String> {
    val charset = when (body.number(0, 1).toInt()) {
        0 -> Charsets.ISO_8859_1
        1 -> Charsets.UTF_16
        2 -> Charsets.UTF_16BE
        else -> Charsets.UTF_8
    }
    val bytes = body.bytes(1L + skip)
    val wide = if (charset == Charsets.UTF_16 || charset == Charsets.UTF_16BE) 2 else 1
    val texts = mutableListOf<String>()
    var from = 0
    while (from < bytes.size) {
        var end = from
        while (end + wide <= bytes.size && (0 until wide).any { bytes[end + it] != 0.toByte() }) end += wide
        texts += String(bytes, from, minOf(end, bytes.size) - from, charset)
        from = end + wide
    }
    return texts
}

private fun id3Picture(body: Window, short: Boolean): Picture {
    val wide = body.number(0, 1) in 1..2
    // The kind of picture comes after the file type: three letters in 2.2, zero-ended later.
    val kind = if (short) 4L else body.afterZero(1, wide = false)
    return Picture(isFrontCover = body.number(kind, 1) == 3L) { body.bytes(body.afterZero(kind + 1, wide)) }
}

private fun Window.afterZero(from: Long, wide: Boolean): Long {
    var at = from
    val step = if (wide) 2 else 1
    while (number(at, step) != 0L) at += step
    return at + step
}

private fun readId3v1(file: Window, found: TagCollector) {
    if (file.size < 128) return
    val tag = file.part(file.size - 128)
    if (tag.latin(0, 3) != "TAG") return
    found.add("TITLE", tag.latin(3, 30).substringBefore('\u0000'))
    found.add("ARTIST", tag.latin(33, 30).substringBefore('\u0000'))
    found.add("ALBUM", tag.latin(63, 30).substringBefore('\u0000'))
    found.add("DATE", tag.latin(93, 4))
}

private fun Window.syncSafe(at: Long): Long = bytes(at, 4).fold(0L) { sum, byte -> (sum shl 7) or (byte.toLong() and 0x7f) }

private fun ByteArray.withoutSyncZeros(): ByteArray {
    val out = ByteArrayOutputStream(size)
    for (i in indices) if (this[i] != 0.toByte() || i == 0 || this[i - 1] != 0xff.toByte()) out.write(this[i].toInt())
    return out.toByteArray()
}

private val FIELDS = mapOf(
    "TIT2" to "TITLE", "TT2" to "TITLE",
    "TPE1" to "ARTIST", "TP1" to "ARTIST",
    "TPE2" to "ALBUMARTIST", "TP2" to "ALBUMARTIST",
    "TALB" to "ALBUM", "TAL" to "ALBUM",
    "TRCK" to "TRACKNUMBER", "TRK" to "TRACKNUMBER",
    "TPOS" to "DISCNUMBER", "TPA" to "DISCNUMBER",
    "TDOR" to "ORIGINALDATE", "TORY" to "ORIGINALDATE",
    "TDRC" to "DATE", "TYER" to "DATE", "TYE" to "DATE",
    "TCON" to "GENRE", "TCO" to "GENRE",
)
