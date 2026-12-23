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

import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.media.RangeReader
import org.simpmusic.fork.sources.media.readFully
import java.io.IOException

/**
 * A part of a file, read by position. Reading past its end fails instead of running on into the next
 * part: sizes in tags come from the file and may be wrong.
 */
internal class Window(private val reader: RangeReader, private val start: Long, val size: Long) {
    constructor(reader: RangeReader) : this(reader, 0, reader.length)
    constructor(bytes: ByteArray) : this(MemoryReader(bytes))

    init {
        if (start < 0 || size < 0 || start + size > reader.length) throw BadTag()
    }

    fun part(at: Long, size: Long = this.size - at): Window {
        if (at < 0 || size < 0 || at + size > this.size) throw BadTag()
        return Window(reader, start + at, size)
    }

    fun bytes(at: Long = 0, count: Long = size - at): ByteArray {
        if (at < 0 || count < 0 || at + count > size || count > MAX_BYTES) throw BadTag()
        val out = ByteArray(count.toInt())
        if (reader.readFully(start + at, out, 0, out.size) != out.size) throw BadTag()
        return out
    }

    /** As many as there are, up to [count]. */
    fun bytesUpTo(at: Long, count: Int): ByteArray = bytes(at, minOf(count.toLong(), size - at).coerceAtLeast(0))

    fun latin(at: Long, count: Int): String = String(bytes(at, count.toLong()), Charsets.ISO_8859_1)

    /** An unsigned number of up to 8 bytes, big end first. */
    fun number(at: Long, bytes: Int): Long = bytes(at, bytes.toLong()).fold(0L) { sum, byte -> (sum shl 8) or (byte.toLong() and 0xff) }

    fun numberLittle(at: Long, bytes: Int): Long =
        bytes(at, bytes.toLong()).foldRight(0L) { byte, sum -> (sum shl 8) or (byte.toLong() and 0xff) }

    companion object {
        /** The largest cover or lyrics worth loading, and a stop for sizes that are nonsense. */
        const val MAX_BYTES = 24L * 1024 * 1024
    }
}

internal class BadTag : IOException("The file's tags are damaged")

/** Null when that part of the file is damaged. Any other failure, such as a lost connection, goes on. */
internal inline fun <T> unlessDamaged(read: () -> T): T? = try {
    read()
} catch (_: BadTag) {
    null
}
