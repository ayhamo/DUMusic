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
package com.maxrave.data.fork.own

import com.maxrave.data.mapping.toLyrics
import com.maxrave.domain.data.model.metadata.Lyrics
import com.maxrave.domain.fork.OwnLyrics
import com.maxrave.domain.fork.OwnLyricsLine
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
        }
    val sync = if (wordByWord) "RICH_SYNCED" else if (synced) "LINE_SYNCED" else "UNSYNCED"
    return SourceLyrics(lyrics = SourceLyrics.LyricsX(lines = rows, syncType = sync)).toLyrics()
}

/** A line without times for its words lights up as one. */
private fun OwnLyricsLine.timedWords(): String {
    val pieces = words.map { (startMs, text) -> TimedPiece(startMs, text) }.ifEmpty { listOf(TimedPiece(startMs ?: 0, text)) }
    return pieces.toRichSyncWords().ifEmpty { EMPTY_LINE }
}
