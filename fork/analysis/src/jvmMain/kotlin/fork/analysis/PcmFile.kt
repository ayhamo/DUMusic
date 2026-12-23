/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import java.io.Closeable
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A song decoded to a file of 16-bit stereo samples, so it takes no memory; the file goes with [close]. */
class PcmFile(private val file: File, override val rate: Int) : SongAudio, Closeable {
    private val input = RandomAccessFile(file, "r")
    override val frames = input.length() / BYTES
    private var bytes = ByteArray(0)

    override fun read(from: Long, count: Int, into: FloatArray) {
        if (bytes.size < count * BYTES) bytes = ByteArray(count * BYTES)
        input.seek(from * BYTES)
        input.readFully(bytes, 0, count * BYTES)
        val samples = ByteBuffer.wrap(bytes, 0, count * BYTES).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until count * 2) into[i] = samples.get(i) / 32768f
    }

    override fun close() {
        input.close()
        file.delete()
    }

    private companion object {
        const val BYTES = 4
    }
}
