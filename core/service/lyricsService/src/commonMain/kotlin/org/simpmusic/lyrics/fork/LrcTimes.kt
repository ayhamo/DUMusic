/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

/** `[mm:ss.xx]`, and what else is around: one-digit minutes, one to three digits after a point or comma, or none. */
private val TIME = Regex("""\s*\[(\d{1,3}):(\d{1,2})(?:[.,](\d{1,3}))?\]""")

/** The times an LRC line starts with, in ms, and the text after them; a chorus can carry several. Null without a time or text. */
internal fun lrcLine(line: String): Pair<List<Long>, String>? {
    val times = mutableListOf<Long>()
    var end = 0
    while (true) {
        val time = TIME.matchAt(line, end) ?: break
        val (minutes, seconds, fraction) = time.destructured
        times += minutes.toLong() * 60_000 + seconds.toLong() * 1000 + fraction.padEnd(3, '0').toLong()
        end = time.range.last + 1
    }
    return if (times.isEmpty() || end == line.length) null else times to line.substring(end)
}
