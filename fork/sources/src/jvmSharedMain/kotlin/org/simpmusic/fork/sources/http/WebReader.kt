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
package org.simpmusic.fork.sources.http

import okhttp3.Request
import okhttp3.Response
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.media.RangeReader
import java.io.IOException

/** A file on a web server, read in parts. The first part also tells how long the file is. */
internal class WebReader(private val web: Web, private val request: Request) : RangeReader {
    private var start: ByteArray = ByteArray(0)
    override var length: Long = 0
        private set

    init {
        // 416 is the answer for an empty file: any range starts after its end.
        web.send(ranged(0, START), alsoFine = 416).use { response ->
            start = if (response.code == 416) ByteArray(0) else response.bytes(START)
            length = if (response.code == 416) 0 else lengthOf(response)
        }
    }

    override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
        if (position >= length) return -1
        val size = minOf(count.toLong(), length - position).toInt()
        val bytes = if (position + size <= start.size) {
            start.copyOfRange(position.toInt(), position.toInt() + size)
        } else {
            web.send(ranged(position, size)).use { response ->
                if (response.code != 206) throw SourceException(Problem.NotSupported, "This server can't send parts of a file")
                response.bytes(size)
            }
        }
        bytes.copyInto(buffer, offset)
        return if (bytes.isEmpty()) -1 else bytes.size
    }

    private fun ranged(from: Long, count: Int): Request =
        request.newBuilder().header("Range", "bytes=$from-${from + count - 1}").build()

    /** Up to [count] of them: a server that ignores the range sends the whole file. */
    private fun Response.bytes(count: Int): ByteArray = try {
        val source = body.source()
        source.request(count.toLong())
        source.readByteArray(minOf(source.buffer.size, count.toLong()))
    } catch (e: IOException) {
        throw networkFailure(e)
    }

    /** `Content-Range: bytes 0-65535/8123456` */
    private fun lengthOf(response: Response): Long =
        response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
            ?: response.header("Content-Length")?.toLongOrNull()?.takeIf { response.code == 200 }
            ?: start.size.toLong()

    private companion object {
        const val START = 64 * 1024
    }
}
