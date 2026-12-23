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

package org.simpmusic.fork.addonplay.files

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.Call
import okhttp3.Response
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.util.TreeMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * What was read of one copy, kept in a file while the app may need it. One connection at a time fetches from where the
 * player reads on, up to [AHEAD] further, and goes on where it stopped when the server stalls.
 */
class CopyFile internal constructor(
    val size: Long,
    val type: String?,
    private val scope: CoroutineScope,
    /** The rest of the file from a byte on. Replaced when a newer link asks for the same file. */
    @Volatile internal var ask: suspend (from: Long, onCall: (Call) -> Unit) -> Response,
) : Closeable {
    /** How many connections of the player read it now. */
    val users = AtomicInteger()
    private val file = File.createTempFile(NAME, null).apply { deleteOnExit() }
    private val disk = RandomAccessFile(file, "rw")

    /** What is there: the first byte of each stretch, and the byte after its last. */
    private val have = TreeMap<Long, Long>()

    /** Grows with everything that happens here. */
    private val news = MutableStateFlow(0L)
    private var fetch: Fetch? = null
    private var readAt = 0L
    private var closed = false

    private class Fetch(var at: Long) {
        @Volatile var call: Call? = null
        var error: IOException? = null
    }

    internal fun begin(
        from: Long,
        first: Response,
    ) {
        synchronized(this) {
            readAt = from
            start(from, first)
        }
    }

    /** Up to [length] bytes from [at], which is inside the file, to [offset] in [into]; waits for them. */
    suspend fun read(
        at: Long,
        into: ByteArray,
        length: Int,
        offset: Int = 0,
    ): Int {
        var mine: Fetch? = null
        while (true) {
            val seen = news.value
            synchronized(this) {
                if (closed) throw IOException("closed")
                val end = endFrom(at)
                mine?.error?.let { if (end == at) throw it }
                // A reader takes the connection over once, not again at every byte another one gets.
                if (mine == null || fetch == null) mine = provide(at, end)
                if (end > at) {
                    disk.seek(at)
                    return disk.read(into, offset, minOf(length.toLong(), end - at).toInt())
                }
            }
            news.first { it != seen }
        }
    }

    private fun endFrom(at: Long): Long = have.floorEntry(at)?.value?.takeIf { it > at } ?: at

    /** Sees to it that what follows [at] is on its way; [end] is where the bytes that are there stop. */
    private fun provide(
        at: Long,
        end: Long,
    ): Fetch? {
        readAt = at
        val now = fetch
        if (end >= size || end - at >= LOW) return now
        if (now != null && (end > at || at - now.at in 0..NEAR)) return now
        // mpv narrows its place down from both sides, so a little before it is fetched too.
        val from = if (end > at) end else maxOf(at - BEFORE, have.floorEntry(at)?.value ?: 0)
        return start(from, null)
    }

    private fun start(
        from: Long,
        first: Response?,
    ): Fetch {
        fetch?.call?.cancel()
        val new = Fetch(from)
        fetch = new
        scope.launch { run(new, first) }
        return new
    }

    private suspend fun run(
        me: Fetch,
        first: Response?,
    ) {
        var given = first
        var stalls = 0
        var stalledAt = me.at
        val buffer = ByteArray(64 * 1024)
        while (true) {
            try {
                val answer = given ?: ask(me.at) { me.call = it }
                given = null
                answer.use {
                    if (it.code != 206 || startOf(it) != me.at || sizeOf(it) != size) throw IOException("not the rest of the file")
                    val source = it.body.byteStream()
                    while (true) {
                        val read = source.read(buffer)
                        if (read < 0) throw IOException("ended early")
                        if (!keep(me, buffer, read)) return
                    }
                }
            } catch (e: IOException) {
                val over =
                    synchronized(this) {
                        if (fetch !== me) return
                        if (me.at - stalledAt > AHEAD / 8) stalls = 0
                        stalledAt = me.at
                        if (++stalls > MAX_STALLS) {
                            me.error = e
                            fetch = null
                        }
                        stalls > MAX_STALLS
                    }
                news.value++
                if (over) return
                delay(AGAIN_MS * stalls)
            }
        }
    }

    /** False when [me] has done enough, or another took over. */
    private fun keep(
        me: Fetch,
        bytes: ByteArray,
        count: Int,
    ): Boolean {
        val more =
            synchronized(this) {
                if (fetch !== me || closed) return false
                disk.seek(me.at)
                disk.write(bytes, 0, count)
                val start = have.floorEntry(me.at)?.takeIf { it.value >= me.at }?.key ?: me.at
                me.at += count
                var end = me.at
                while (true) {
                    val next = have.higherEntry(start)?.takeIf { it.key <= end } ?: break
                    end = maxOf(end, next.value)
                    have.remove(next.key)
                }
                have[start] = maxOf(end, have[start] ?: 0)
                // Done at the end, at bytes that are there already, or far enough ahead of the reader.
                val go = end == me.at && me.at < size && me.at - readAt < AHEAD
                if (!go) fetch = null
                go
            }
        news.value++
        return more
    }

    override fun close() {
        synchronized(this) {
            if (closed) return
            closed = true
            fetch?.call?.cancel()
            fetch = null
            disk.close()
            file.delete()
        }
        news.value++
    }

    internal companion object {
        const val NAME = "simpmusic-copy"
        private const val AHEAD = 8L * 1024 * 1024
        private const val LOW = 4L * 1024 * 1024
        private const val NEAR = 512L * 1024
        private const val BEFORE = 256L * 1024
        private const val MAX_STALLS = 3
        private const val AGAIN_MS = 250L
        private val PLACE = Regex("bytes\\s+(\\d+)-\\d+/(\\d+)")

        private fun place(answer: Response) = answer.header("Content-Range")?.let { PLACE.find(it) }?.groupValues

        fun startOf(answer: Response): Long? = place(answer)?.get(1)?.toLongOrNull()

        fun sizeOf(answer: Response): Long? = place(answer)?.get(2)?.toLongOrNull()
    }
}
