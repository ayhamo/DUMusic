/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.lyrics

import org.simpmusic.fork.subsonic.model.AgentRow
import org.simpmusic.fork.subsonic.model.CueLineRow
import org.simpmusic.fork.subsonic.model.LineRow
import org.simpmusic.fork.subsonic.model.LyricsRow

internal fun LyricsRow.toSongLyrics(): SongLyrics {
    val cuesByLine = cueLine.groupBy { it.index }
    val lines = line.mapIndexed { index, row -> row.toLine(cuesByLine[index].orEmpty(), agents) }
    return SongLyrics(
        kind = kind ?: SongLyrics.MAIN,
        language = lang?.takeUnless { it in UNKNOWN_LANGUAGES },
        synced = synced,
        lines = if (offset == 0L) lines else lines.map { it.sooner(offset) },
    )
}

private fun LineRow.toLine(cues: List<CueLineRow>, agents: List<AgentRow>): LyricLine {
    val voices = cues.filter { it.cue.isNotEmpty() }.map { it.toVoice(this, agents) }
    if (voices.isNotEmpty()) return LyricLine(start, end, value, voices)
    // A server without word timing passes the file's own word stamps on inside the text.
    val stamped = readWordStamps(value) ?: return LyricLine(start, end, value)
    return LyricLine(start, end, stamped.text, listOf(stamped).filter { it.words.isNotEmpty() })
}

private fun CueLineRow.toVoice(line: LineRow, agents: List<AgentRow>): LyricVoice {
    val offsets = Utf8Offsets(value)
    val agent = agents.firstOrNull { it.id == agentId }
    val words = cue.mapIndexed { i, word ->
        val range = offsets.charRange(word.byteStart, word.byteEnd)
        LyricWord(
            startMs = word.start,
            endMs = word.end ?: cue.getOrNull(i + 1)?.start ?: end ?: line.end,
            text = range?.let(value::substring) ?: word.value,
            range = range,
        )
    }
    return LyricVoice(agent?.role, agent?.name, value, words)
}

/** OpenSubsonic's offset is "positive = sooner". */
private fun LyricLine.sooner(offset: Long): LyricLine {
    fun move(time: Long) = (time - offset).coerceAtLeast(0)
    return copy(
        startMs = startMs?.let(::move),
        endMs = endMs?.let(::move),
        voices = voices.map { voice ->
            voice.copy(words = voice.words.map { it.copy(startMs = move(it.startMs), endMs = it.endMs?.let(::move)) })
        },
    )
}

private val UNKNOWN_LANGUAGES = setOf("xxx", "und")
