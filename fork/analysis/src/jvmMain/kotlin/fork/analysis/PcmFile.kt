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
