/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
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

/**
 * A song decoded to a file of stereo samples, so it takes no memory; the file goes with [close]. 16-bit, or [floats]: a loud
 * song's decoded peaks go over full scale, and 16 bits cut them off, which crackles.
 */
class PcmFile(private val file: File, override val rate: Int, private val floats: Boolean = false) : SongAudio, Closeable {
    private val input = RandomAccessFile(file, "r")
    private val each = if (floats) FLOAT_BYTES else BYTES
    override val frames = input.length() / each
    private var bytes = ByteArray(0)

    override fun read(from: Long, count: Int, into: FloatArray) {
        if (bytes.size < count * each) bytes = ByteArray(count * each)
        input.seek(from * each)
        input.readFully(bytes, 0, count * each)
        val read = ByteBuffer.wrap(bytes, 0, count * each).order(ByteOrder.LITTLE_ENDIAN)
        if (floats) {
            read.asFloatBuffer().get(into, 0, count * 2)
            return
        }
        val samples = read.asShortBuffer()
        for (i in 0 until count * 2) into[i] = samples.get(i) / 32768f
    }

    override fun close() {
        input.close()
        file.delete()
    }

    companion object {
        private const val BYTES = 4

        /** A frame of two floats. */
        const val FLOAT_BYTES = 8
    }
}
