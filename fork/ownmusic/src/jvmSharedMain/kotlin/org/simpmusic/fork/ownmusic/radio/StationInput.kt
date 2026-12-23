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
package org.simpmusic.fork.ownmusic.radio

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

/** A station's sound without an end: when the connection drops it is made again, a few times in a row at most. */
internal class StationInput(
    private val pauseMs: Long = 1_000,
    private val open: () -> InputStream,
) : InputStream() {
    // The first time is outside of read, so that a station that is off is known at once.
    private var input = open()
    private var failures = 0

    @Volatile
    private var closed = false

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
        if (count == 0) return 0
        while (!closed) {
            val problem = try {
                if (failures > 0) again()
                val read = input.read(buffer, offset, count)
                if (read > 0) {
                    failures = 0
                    return read
                }
                SourceException(Problem.Unreachable, "The station stopped sending")
            } catch (e: IOException) {
                if (closed || (e is InterruptedIOException && e !is SocketTimeoutException)) throw e
                e as? SourceException ?: SourceException(Problem.Unreachable, "The connection to the station was lost", e.javaClass.simpleName)
            }
            if (++failures > MAX_FAILURES) throw problem
            Thread.sleep(pauseMs * failures)
        }
        return -1
    }

    private fun again() {
        input.close()
        val next = open()
        if (closed) next.close()
        input = next
    }

    override fun close() {
        closed = true
        input.close()
    }

    private companion object {
        const val MAX_FAILURES = 5
    }
}
