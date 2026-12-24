/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.lyrics

import org.simpmusic.fork.sources.model.Lyrics
import org.simpmusic.fork.sources.model.LyricsLine
import org.simpmusic.fork.sources.model.LyricsWord

private const val TIME = """(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?"""
private val LINE_TIMES = Regex("""^((?:\[$TIME]\s*)+)(.*)$""")
private val LINE_TIME = Regex("""\[$TIME]""")
private val WORD_TIME = Regex("""<$TIME>""")
private val HEADER = Regex("""^\[([A-Za-z#]+):([^]]*)]$""")
private val VOICE = Regex("""^v\d+:\s*""")

/** [text] as lyrics: LRC, LRC with word times (`<00:12.30>word`), or plain lines. Null when nothing is sung in it. */
internal fun parseLyrics(text: String): Lyrics? {
    val rows = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val headers = rows.mapNotNull(HEADER::matchEntire).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
    // A positive offset means the lyrics should come earlier.
    val shift = -(headers["offset"]?.toLongOrNull() ?: 0)
    val timed = rows.flatMap { timedLines(it, shift) }.sortedBy { it.startMs }
    val lines = timed.takeIf { all -> all.any { it.text.isNotEmpty() } }?.withEnds()
        ?: rows.filterNot { HEADER.matches(it) || LINE_TIMES.matches(it) }.map { LyricsLine(null, it) }
    if (lines.isEmpty()) return null
    return Lyrics(lines, synced = lines.first().startMs != null, language = headers["la"])
}

/** One row can have several times, for a line that is sung again. */
private fun timedLines(row: String, shift: Long): List<LyricsLine> {
    val match = LINE_TIMES.matchEntire(row) ?: return emptyList()
    val content = match.groupValues.last().replace(VOICE, "")
    return LINE_TIME.findAll(match.groupValues[1]).map { time ->
        val start = (time.millis() + shift).coerceAtLeast(0)
        val words = words(content, start, shift)
        LyricsLine(start, if (words.isEmpty()) content.trim() else words.joinToString("") { it.text }.trim(), words = words)
    }.toList()
}

/**
 * Each word lasts until the next time. A time with nothing after it only ends the word before. What comes
 * before the first time is sung from the line's [start].
 */
private fun words(content: String, start: Long, shift: Long): List<LyricsWord> {
    val times = WORD_TIME.findAll(content).toList()
    val first = times.firstOrNull() ?: return emptyList()
    val before = content.substring(0, first.range.first)
    val lead = if (before.isBlank()) null else LyricsWord(start, (first.millis() + shift).coerceAtLeast(start), before)
    return listOfNotNull(lead) + times.mapIndexedNotNull { i, time ->
        val next = times.getOrNull(i + 1)
        val text = content.substring(time.range.last + 1, next?.range?.first ?: content.length)
        if (text.isBlank()) null else LyricsWord((time.millis() + shift).coerceAtLeast(0), next?.let { it.millis() + shift }, text)
    }
}

private fun List<LyricsLine>.withEnds(): List<LyricsLine> = mapIndexed { i, line ->
    val end = getOrNull(i + 1)?.startMs
    val last = line.words.lastOrNull()
    val words = if (last != null && last.endMs == null) line.words.dropLast(1) + last.copy(endMs = end) else line.words
    line.copy(endMs = end, words = words)
}

/** One digit is tenths, two are hundredths, three are thousandths. */
private fun MatchResult.millis(): Long {
    val (minutes, seconds, fraction) = destructured
    return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fraction.padEnd(3, '0').toLong()
}
