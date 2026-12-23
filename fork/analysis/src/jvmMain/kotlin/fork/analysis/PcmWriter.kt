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
import java.io.OutputStream
import kotlin.math.roundToInt

/** Writes a song while it is decoded; [finish] gives it back to read. A song longer than [longestSec] is cut just past it. */
class PcmWriter(private val file: File, private val longestSec: Double) : Closeable {
    private var out: OutputStream? = null
    private var rate = 0
    private var frames = 0L
    private var bytes = ByteArray(0)
    private var kept = false

    @Volatile
    var full = false
        private set

    /** [songSecond] is the first sample's time: silence fills what comes before it. */
    fun begin(songSecond: Double, sampleRate: Int) {
        rate = sampleRate
        val stream = file.outputStream().buffered(1 shl 16)
        out = stream
        frames = (songSecond * rate).toLong().coerceIn(0, 60L * rate)
        stream.write(ByteArray(frames.toInt() * 4))
    }

    fun push(stereo: FloatArray, count: Int) {
        val stream = out ?: return
        if (full) return
        if (bytes.size < count * 4) bytes = ByteArray(count * 4)
        for (i in 0 until count * 2) {
            val v = (stereo[i] * 32768f).roundToInt().coerceIn(-32768, 32767)
            bytes[2 * i] = v.toByte()
            bytes[2 * i + 1] = (v shr 8).toByte()
        }
        stream.write(bytes, 0, count * 4)
        frames += count
        if (frames > (longestSec + 1) * rate) full = true
    }

    /** Null when nothing was decoded. */
    fun finish(): PcmFile? {
        out?.close()
        out = null
        if (frames == 0L) return null
        kept = true
        return PcmFile(file, rate)
    }

    override fun close() {
        out?.close()
        out = null
        if (!kept) file.delete()
    }
}
