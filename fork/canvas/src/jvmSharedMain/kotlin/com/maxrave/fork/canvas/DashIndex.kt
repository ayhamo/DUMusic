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
package com.maxrave.fork.canvas

import java.nio.ByteBuffer

/** A DASH stream's segment index (`sidx`): the bytes and the time of each fragment. */
internal class DashIndex(
    private val timescale: Long,
    private val startTime: Long,
    private val sizes: LongArray,
    private val durations: LongArray,
) {
    /** Bytes [from]..[to], both included. */
    data class Range(
        val from: Long,
        val to: Long,
    )

    /** The fragments that hold [startSec]..[endSec]. The first fragment begins at byte [firstByte]. */
    fun range(
        startSec: Double,
        endSec: Double,
        firstByte: Long,
    ): Range? {
        var byte = firstByte
        var time = startTime
        var from = -1L
        var to = -1L
        for (i in sizes.indices) {
            val begins = time / timescale.toDouble()
            time += durations[i]
            val ends = time / timescale.toDouble()
            if (ends > startSec && begins < endSec) {
                if (from < 0) from = byte
                to = byte + sizes[i] - 1
            }
            byte += sizes[i]
        }
        return if (from < 0) null else Range(from, to)
    }

    companion object {
        fun parse(
            bytes: ByteArray,
            at: Int,
        ): DashIndex? =
            runCatching {
                val box = ByteBuffer.wrap(bytes).position(at) as ByteBuffer
                box.getInt()
                if (box.getInt() != 0x73696478) return null // "sidx"
                val version = box.getInt() ushr 24
                box.getInt() // reference id
                val timescale = box.getInt().unsigned()
                val startTime = if (version == 0) box.getInt().unsigned() else box.getLong()
                val firstOffset = if (version == 0) box.getInt().unsigned() else box.getLong()
                if (firstOffset != 0L || timescale == 0L) return null
                box.getShort()
                val count = box.getShort().toInt() and 0xFFFF
                val sizes = LongArray(count)
                val durations = LongArray(count)
                for (i in 0 until count) {
                    sizes[i] = box.getInt().toLong() and 0x7FFFFFFF
                    durations[i] = box.getInt().unsigned()
                    box.getInt()
                }
                DashIndex(timescale, startTime, sizes, durations)
            }.getOrNull()
    }
}

internal fun Int.unsigned(): Long = toLong() and 0xFFFFFFFFL
