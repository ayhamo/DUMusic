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
        val words = words(content, shift)
        LyricsLine(start, if (words.isEmpty()) content.trim() else words.joinToString("") { it.text }.trim(), words = words)
    }.toList()
}

/** Each word lasts until the next time. A time with nothing after it only ends the word before. */
private fun words(content: String, shift: Long): List<LyricsWord> {
    val times = WORD_TIME.findAll(content).toList()
    return times.mapIndexedNotNull { i, time ->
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
