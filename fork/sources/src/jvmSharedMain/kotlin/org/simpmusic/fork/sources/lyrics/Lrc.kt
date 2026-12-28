/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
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
private val VOICE = Regex("""^(v\d+):\s*""")

/** A background voice at the end of its line: `[bg:oh <00:12.30>yeah]`. */
private val BACKGROUND = Regex("""\s*\[bg:(.*)]$""", RegexOption.IGNORE_CASE)

/** [text] as lyrics: LRC, LRC with word times (`<00:12.30>word`), or plain lines. Null when nothing is sung in it. */
internal fun parseLyrics(text: String): Lyrics? {
    val rows = text.removePrefix("\uFEFF").lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    val headers = rows.mapNotNull(HEADER::matchEntire).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }
    // A positive offset means the lyrics should come earlier.
    val shift = -(headers["offset"]?.toLongOrNull() ?: 0)
    val timed = rows.flatMap { timedLines(it, shift) }.sortedBy { it.startMs }
    // Lines of notes go only once each line has its end, so that the line before still ends where the notes begin.
    val lines = timed.withEnds().sungOnly()
        .ifEmpty { rows.filterNot { HEADER.matches(it) || LINE_TIMES.matches(it) }.map { LyricsLine(null, it) }.sungOnly() }
    if (lines.isEmpty()) return null
    return Lyrics(lines, synced = lines.first().startMs != null, language = headers["la"])
}

/** One row can have several times, for a line that is sung again. */
private fun timedLines(row: String, shift: Long): List<LyricsLine> {
    val match = LINE_TIMES.matchEntire(row) ?: return emptyList()
    val voice = VOICE.find(match.groupValues.last())
    val whole = match.groupValues.last().removePrefix(voice?.value.orEmpty())
    val behind = BACKGROUND.find(whole)
    val content = if (behind == null) whole else whole.substring(0, behind.range.first)
    val background = behind?.groupValues?.get(1)?.trim().orEmpty()
    return LINE_TIME.findAll(match.groupValues[1]).map { time ->
        val start = (time.millis() + shift).coerceAtLeast(0)
        val words = words(content, background, start, shift)
        val sung = if (words.isEmpty()) "${content.trim()} $background" else words.joinToString("") { it.text }
        LyricsLine(start, sung.trim(), words = words, singer = voice?.groupValues?.get(1))
    }.toList()
}

/** The line's words, then those of its [background] voice. Empty when neither has word times. */
private fun words(content: String, background: String, start: Long, shift: Long): List<LyricsWord> {
    val lead = words(content, start, shift)
    val behind = words(background, start, shift)
    if (lead.isEmpty() && behind.isEmpty()) return emptyList()
    // A voice without times of its own is sung from the line's start. The space keeps the two voices' words apart.
    val own = lead.ifEmpty { listOfNotNull(content.trim().takeIf { it.isNotEmpty() }?.let { LyricsWord(start, null, it) }) }
    val other = behind.ifEmpty { listOfNotNull(background.takeIf { it.isNotEmpty() }?.let { LyricsWord(start, null, it) }) }
    return own + other.mapIndexed { i, word -> word.copy(text = if (i == 0) " ${word.text.trimStart()}" else word.text, background = true) }
}

/**
 * Each word lasts until the next time. A time with nothing after it only ends the word before. What comes
 * before the first time is sung from the line's [start], or from that time when it is earlier.
 */
private fun words(content: String, start: Long, shift: Long): List<LyricsWord> {
    val times = WORD_TIME.findAll(content).toList()
    val first = times.firstOrNull() ?: return emptyList()
    val before = content.substring(0, first.range.first)
    val firstMs = (first.millis() + shift).coerceAtLeast(0)
    val lead = if (before.isBlank()) null else LyricsWord(minOf(start, firstMs), firstMs, before)
    return listOfNotNull(lead) + times.mapIndexedNotNull { i, time ->
        val next = times.getOrNull(i + 1)
        val text = content.substring(time.range.last + 1, next?.range?.first ?: content.length)
        if (text.isBlank()) null else LyricsWord((time.millis() + shift).coerceAtLeast(0), next?.let { it.millis() + shift }, text)
    }
}

private fun List<LyricsLine>.withEnds(): List<LyricsLine> = mapIndexed { i, line ->
    val end = getOrNull(i + 1)?.startMs
    line.copy(endMs = end, words = line.words.map { if (it.endMs == null) it.copy(endMs = end) else it })
}

/** One digit is tenths, two are hundredths, three are thousandths. */
private fun MatchResult.millis(): Long {
    val (minutes, seconds, fraction) = destructured
    return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fraction.padEnd(3, '0').toLong()
}
