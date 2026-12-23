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
import java.io.InputStream

/** An HLS station as one stream: its pieces one after the other, asking for the list again when they run out. */
internal class HlsInput(
    private val web: StationWeb,
    address: String,
    private val pause: (Long) -> Unit = Thread::sleep,
) : InputStream() {
    private var list = address
    private val waiting = ArrayDeque<RadioPlaylist.Piece>()
    private var last = -1L
    private var start: String? = null
    private var piece: InputStream? = null

    @Volatile
    private var closed = false

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(buffer: ByteArray, offset: Int, count: Int): Int {
        if (count == 0) return 0
        while (!closed) {
            val read = piece?.read(buffer, offset, count) ?: -1
            if (read > 0) return read
            piece?.close()
            piece = next() ?: return -1
        }
        return -1
    }

    private fun next(): InputStream? {
        if (waiting.isEmpty() && !refill()) return null
        val next = waiting.first()
        if (next.start != null && next.start != start) {
            start = next.start
            return web.bytes(next.start)
        }
        waiting.removeFirst()
        last = next.number
        return web.bytes(next.address)
    }

    /** False at the end of a list that has one. */
    private fun refill(): Boolean {
        repeat(MAX_ASKS) {
            val (text, here) = web.text(list)
            val now = RadioPlaylist.hls(text, here)
            if (now.locked) throw SourceException(Problem.NotSupported, "This station's stream is locked")
            if (now.variants.isNotEmpty()) {
                list = now.variants.first()
                return@repeat
            }
            // A station that started counting anew has a lower number than the last one played.
            if (now.pieces.isNotEmpty() && now.pieces.last().number < last) last = -1
            val fresh = now.pieces.filter { it.number > last }
            // The beginning is a few pieces before the newest one, as every player does it.
            waiting += if (last < 0 && !now.ended) fresh.takeLast(BEHIND) else fresh
            if (waiting.isNotEmpty()) return true
            if (now.ended || closed) return false
            pause((now.seconds * 500).toLong().coerceIn(500, 5_000))
        }
        throw SourceException(Problem.Server, "The station stopped sending")
    }

    override fun close() {
        closed = true
        piece?.close()
    }

    private companion object {
        const val BEHIND = 3
        const val MAX_ASKS = 12
    }
}
