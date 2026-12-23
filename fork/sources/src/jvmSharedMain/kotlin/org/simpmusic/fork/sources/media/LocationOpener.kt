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

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.http.Web
import org.simpmusic.fork.sources.http.forSources
import org.simpmusic.fork.sources.http.networkFailure
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.URI

/**
 * A file's bytes from some position on. [length] is that of the whole file, null when it isn't known (a
 * song the server converts while it plays); [seekable] is whether another position can be asked for.
 */
class OpenedBytes(val input: InputStream, val length: Long?, val type: String?, val seekable: Boolean) : AutoCloseable {
    override fun close() = input.close()
}

/**
 * Whether a file that begins with [start] is no song or picture but a server's message: many send their
 * errors and sign-in pages as if all were well. [type] alone proves nothing, simple servers call songs text.
 */
fun isMessage(start: ByteArray, count: Int = start.size, type: String? = null): Boolean {
    if (count <= 0) return false
    val first = (0 until count).firstOrNull { start[it].toInt().toChar() !in BLANKS } ?: return true
    if (start[first] == '<'.code.toByte() || start[first] == '{'.code.toByte()) return true
    return type != null && TEXT_TYPES.any { it in type.lowercase() } &&
        (0 until count).none { start[it].toInt() in 0 until 32 && start[it].toInt().toChar() !in BLANKS }
}

/** The same for a file on this device, which an older version may have stored. Blocks. */
fun File.holdsMessage(): Boolean = inputStream().use { input ->
    val start = ByteArray(MESSAGE_START)
    isMessage(start, input.read(start))
}

private const val BLANKS = " \t\r\n"
private const val MESSAGE_START = 256
private val TEXT_TYPES = listOf("text/", "json", "xml", "html")

/** Opens any [MediaLocation] but Android's `content:` ones. Blocks; failures are [SourceException]s. */
class LocationOpener(http: OkHttpClient) {
    private val web = Web(http.forSources())

    /**
     * Goes on by itself when the connection drops in the middle, where the server can send parts of a
     * file. [onGiveUp] hears when that didn't help and reading fails.
     */
    fun open(location: MediaLocation, position: Long = 0, onGiveUp: (SourceException) -> Unit = {}): OpenedBytes {
        val first = openOnce(location, position)
        val reopen: ((Long) -> InputStream)? = if (first.seekable) ({ openOnce(location, it).input }) else null
        return OpenedBytes(SteadyInput(first.input, position, onGiveUp = onGiveUp, reopen = reopen), first.length, first.type, first.seekable)
    }

    private fun openOnce(location: MediaLocation, position: Long): OpenedBytes = try {
        when (location) {
            is MediaLocation.Http -> openHttp(location, position)
            is MediaLocation.Reader -> openReader(location.open(), position)
            is MediaLocation.Local -> openFile(File(URI(location.uri)), position)
        }
    } catch (e: IOException) {
        throw networkFailure(e)
    }

    private fun openHttp(location: MediaLocation.Http, position: Long): OpenedBytes {
        val request = Request.Builder().url(location.url)
        location.headers.forEach { (name, value) -> request.header(name, value) }
        request.header("Range", "bytes=$position-").header("Accept-Encoding", "identity")
        val response = web.send(request.build(), alsoFine = AFTER_THE_END)
        // Only the start of a file tells: in its middle there can be any bytes.
        if (response.code == 200 || position == 0L) refuseMessage(response)
        val total = response.header("Content-Range")?.substringAfter('/')?.toLongOrNull()
        return when (response.code) {
            AFTER_THE_END -> response.use { OpenedBytes(ByteArrayInputStream(ByteArray(0)), total ?: position, null, seekable = true) }
            206 -> {
                val length = total ?: response.body.contentLength().takeIf { it >= 0 }?.plus(position)
                OpenedBytes(response.body.byteStream(), length, response.header("Content-Type"), seekable = true)
            }
            // The whole file, whatever was asked for.
            else -> {
                val input = response.body.byteStream()
                try {
                    skip(input, position)
                } catch (e: IOException) {
                    response.close()
                    throw e
                }
                OpenedBytes(input, response.body.contentLength().takeIf { it >= 0 }, response.header("Content-Type"), seekable = false)
            }
        }
    }

    private fun refuseMessage(response: Response) {
        val start = ByteArray(MESSAGE_START)
        val count = try {
            response.body.source().peek().read(start)
        } catch (e: IOException) {
            // Whoever reads the bytes meets a dropped connection again, and may go on after it.
            if (e !is InterruptedIOException || e is SocketTimeoutException) return
            response.close()
            throw e
        }
        if (!isMessage(start, count, response.header("Content-Type"))) return
        response.close()
        throw SourceException(Problem.Server, "The server sent a message instead of the file")
    }

    private fun openReader(reader: RangeReader, position: Long) =
        OpenedBytes(ReaderInput(reader, position), reader.length, null, seekable = true)

    private fun openFile(file: File, position: Long): OpenedBytes {
        if (!file.isFile) throw SourceException(Problem.NotFound, "The file isn't there any more")
        val input = file.inputStream()
        skip(input, position)
        return OpenedBytes(input, file.length(), null, seekable = true)
    }

    private fun skip(input: InputStream, count: Long) {
        var left = count
        val rest = ByteArray(64 * 1024)
        while (left > 0) {
            val read = input.read(rest, 0, minOf(left, rest.size.toLong()).toInt())
            if (read < 0) return
            left -= read
        }
    }

    private companion object {
        const val AFTER_THE_END = 416
    }
}

private class ReaderInput(private val reader: RangeReader, private var position: Long) : InputStream() {
    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
        if (count == 0) return 0
        val read = reader.read(position, buffer, offset, count)
        if (read > 0) position += read
        return if (read <= 0) -1 else read
    }

    override fun close() = reader.close()
}

/** Opens the file again where it was when reading fails, a few times in a row at most. Without [reopen] it only reports. */
internal class SteadyInput(
    private var input: InputStream,
    private var position: Long,
    private val pauseMs: Long = 500,
    private val onGiveUp: (SourceException) -> Unit = {},
    private val reopen: ((Long) -> InputStream)?,
) : InputStream() {
    private var failures = 0

    @Volatile
    private var closed = false

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
        while (true) {
            try {
                if (failures > 0) again()
                val read = input.read(buffer, offset, count)
                failures = 0
                if (read > 0) position += read
                return read
            } catch (e: IOException) {
                // Closed or interrupted: nobody waits for these bytes any more.
                if (closed || (e is InterruptedIOException && e !is SocketTimeoutException)) throw e
                failures++
                if (reopen == null || failures > MAX_FAILURES) throw networkFailure(e).also(onGiveUp)
                Thread.sleep(pauseMs * failures)
            }
        }
    }

    private fun again() {
        input.close()
        val next = checkNotNull(reopen)(position)
        if (closed) next.close()
        input = next
    }

    override fun close() {
        closed = true
        input.close()
    }

    private companion object {
        const val MAX_FAILURES = 3
    }
}
