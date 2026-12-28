/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import com.maxrave.data.mapping.toLyrics
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.fork.OwnLyrics
import com.maxrave.domain.fork.OwnLyricsLine
import org.simpmusic.lyrics.fork.withSidesOf
import org.simpmusic.lyrics.parser.TimedPiece
import org.simpmusic.lyrics.parser.toRichSyncWords
import org.simpmusic.lyrics.domain.Lyrics as SourceLyrics

private const val EMPTY_LINE = "♫"

/** As SimpMusic's lyrics view reads them, word by word when any line is. */
internal fun OwnLyrics.toLyrics(): Lyrics {
    val wordByWord = synced && lines.any { it.words.isNotEmpty() }
    val rows =
        lines.mapIndexed { i, line ->
            val end = line.endMs ?: lines.getOrNull(i + 1)?.startMs
            SourceLyrics.LyricsX.Line(
                startTimeMs = (line.startMs ?: 0).toString(),
                endTimeMs = (end ?: 0).toString(),
                syllables = emptyList(),
                words = if (wordByWord) line.timedWords() else line.text.ifBlank { if (synced) EMPTY_LINE else "" },
            )
        }.withSidesOf(lines.map { it.singer })
    val sync = if (wordByWord) "RICH_SYNCED" else if (synced) "LINE_SYNCED" else "UNSYNCED"
    return SourceLyrics(lyrics = SourceLyrics.LyricsX(lines = rows, syncType = sync)).toLyrics()
}

/** A line without times for its words lights up as one. */
private fun OwnLyricsLine.timedWords(): String {
    val pieces = words.map { (startMs, text) -> TimedPiece(startMs, text) }.ifEmpty { listOf(TimedPiece(startMs ?: 0, text)) }
    return pieces.toRichSyncWords().ifEmpty { EMPTY_LINE }
}
