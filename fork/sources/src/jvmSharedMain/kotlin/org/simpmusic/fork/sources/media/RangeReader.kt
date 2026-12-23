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
package org.simpmusic.fork.sources.media

import java.io.Closeable
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** A file read from any position. Calls block; use one reader from one thread at a time. */
interface RangeReader : Closeable {
    val length: Long

    /** Reads up to [count] bytes at [position] into [buffer]; -1 at the end of the file. */
    fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int

    override fun close() {}
}

/** Everything in it, when that is no more than [limit] bytes. */
internal fun RangeReader.readAll(limit: Int): ByteArray {
    if (length > limit) throw IOException("The file is too large")
    val all = ByteArray(length.toInt())
    val read = readFully(0, all, 0, all.size)
    return if (read == all.size) all else all.copyOf(read)
}

/** Reads until [count] bytes are there or the file ends, and gives how many. */
internal fun RangeReader.readFully(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
    var done = 0
    while (done < count) {
        val read = read(position + done, buffer, offset + done, count - done)
        if (read <= 0) break
        done += read
    }
    return done
}

class MemoryReader(private val bytes: ByteArray) : RangeReader {
    override val length: Long get() = bytes.size.toLong()

    override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
        if (position >= bytes.size) return -1
        val size = minOf(count, bytes.size - position.toInt())
        bytes.copyInto(buffer, offset, position.toInt(), position.toInt() + size)
        return size
    }
}

/** [alsoClose] is whatever the channel came from. */
internal class ChannelReader(private val channel: FileChannel, private val alsoClose: Closeable? = null) : RangeReader {
    override val length: Long = channel.size()

    override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int =
        channel.read(ByteBuffer.wrap(buffer, offset, count), position)

    override fun close() {
        channel.close()
        alsoClose?.close()
    }
}

/** Reads [source] in blocks and keeps the last few, so that many small reads don't become many requests. */
internal class BlockReader(private val source: RangeReader, private val blockSize: Int = 64 * 1024) : RangeReader by source {
    private val blocks = object : LinkedHashMap<Long, ByteArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, ByteArray>) = size > BLOCKS
    }

    override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
        if (position >= length) return -1
        if (count >= blockSize) return source.read(position, buffer, offset, count)
        val number = position / blockSize
        val block = blocks[number] ?: load(number).also { blocks[number] = it }
        val from = (position % blockSize).toInt()
        val size = minOf(count, block.size - from)
        if (size <= 0) return -1
        block.copyInto(buffer, offset, from, from + size)
        return size
    }

    private fun load(number: Long): ByteArray {
        val start = number * blockSize
        val block = ByteArray(minOf(blockSize.toLong(), length - start).toInt())
        val read = source.readFully(start, block, 0, block.size)
        return if (read == block.size) block else block.copyOf(read)
    }

    private companion object {
        const val BLOCKS = 8
    }
}
