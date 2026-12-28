/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.lyrics

import org.simpmusic.fork.sources.model.LyricsLine

/** Without the lines of notes ("♪"), which nobody sings. The line before one still ends where the notes begin. */
internal fun List<LyricsLine>.sungOnly(): List<LyricsLine> = mapIndexedNotNull { i, line ->
    val next = getOrNull(i + 1)
    when {
        !line.isSung() -> null
        line.endMs == null && next != null && !next.isSung() -> line.copy(endMs = next.startMs)
        else -> line
    }
}

/** Whether there is a letter or a digit in it, of any script. */
private fun LyricsLine.isSung(): Boolean = text.codePoints().anyMatch { Character.isLetterOrDigit(it) }
