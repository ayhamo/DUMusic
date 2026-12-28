/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.model

/** A song's lyrics. Times are in the song's own time. */
data class Lyrics(
    val lines: List<LyricsLine>,
    /** Whether the lines have times. */
    val synced: Boolean,
    val language: String? = null,
) {
    val wordTimed: Boolean get() = lines.any { it.words.isNotEmpty() }
}

/** [words] is empty without word timing; joined together they give [text]. */
data class LyricsLine(
    val startMs: Long?,
    val text: String,
    val endMs: Long? = null,
    val words: List<LyricsWord> = emptyList(),
    /** Who sings the line, as the file names them ("v1"). */
    val singer: String? = null,
)

/** [background]: sung behind the line. Such words come after the line's own. */
data class LyricsWord(val startMs: Long, val endMs: Long?, val text: String, val background: Boolean = false)
