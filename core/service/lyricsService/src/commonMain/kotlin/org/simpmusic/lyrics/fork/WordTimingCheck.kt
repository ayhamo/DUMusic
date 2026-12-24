/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import org.simpmusic.lyrics.domain.Lyrics
import org.simpmusic.lyrics.parser.isWrittenWithoutSpaces
import kotlin.math.abs

/*
 * Word times that cannot be the singer's: words outside their line, out of order, or a line's time shared out
 * evenly. The idea and the limits are Prism's (`WordTiming.kt`, GPL-3.0), rewritten for lines that store only
 * where a word starts, in hundredths of a second.
 */

private const val LINE_SLACK_MS = 1_000L
private const val ORDER_SLACK_MS = 50L

/** Two starts rounded to 10 ms can make equal lengths differ by this much. */
private const val ROUNDING_MS = 10L
private const val BAD_SHARE = 0.3
private const val EVEN_SHARE = 0.7
private const val MIN_EVEN_LINES = 3

/** Fewer equal gaps than this can happen in real singing. */
private const val MIN_GAPS = 3

private val STAMP = Regex("""<(\d{2,}):(\d{2})\.(\d{2,3})>""")

/** These lyrics, or the same ones line by line when their word times are not the singer's. */
fun Lyrics.withCheckedWordTiming(): Lyrics {
    val body = lyrics ?: return this
    val lines = body.lines.orEmpty()
    if (body.syncType != "RICH_SYNCED" || !hasBadWordTiming(lines)) return this
    return copy(lyrics = body.copy(lines = lines.map { it.copy(words = it.words.withoutStamps()) }, syncType = "LINE_SYNCED"))
}

private class TimedLine(
    val startMs: Long,
    /** Null when the file doesn't say. */
    val endMs: Long?,
    val wordStarts: List<Long>,
)

private fun hasBadWordTiming(lines: List<Lyrics.LyricsX.Line>): Boolean {
    val timed = lines.mapNotNull { it.timed() }
    if (timed.isEmpty()) return false
    if (timed.count { !it.fits() } >= timed.size * BAD_SHARE) return true
    val even = timed.mapNotNull { it.isSharedOut() }
    return even.size >= MIN_EVEN_LINES && even.count { it } >= even.size * EVEN_SHARE
}

private fun Lyrics.LyricsX.Line.timed(): TimedLine? {
    val start = startTimeMs.toLongOrNull() ?: return null
    val stamps = STAMP.findAll(words).toList()
    val starts =
        stamps.mapIndexedNotNull { index, stamp ->
            val textEnd = stamps.getOrNull(index + 1)?.range?.first ?: words.length
            stamp.milliseconds().takeIf { words.substring(stamp.range.last + 1, textEnd).isNotBlank() }
        }
    return if (starts.size < 2) null else TimedLine(start, endTimeMs.toLongOrNull()?.takeIf { it > start }, starts)
}

private fun MatchResult.milliseconds(): Long {
    val (minutes, seconds, fraction) = destructured
    return minutes.toLong() * 60_000 + seconds.toLong() * 1_000 + fraction.padEnd(3, '0').toLong()
}

private fun TimedLine.fits(): Boolean {
    val allowed = (startMs - LINE_SLACK_MS)..((endMs ?: (Long.MAX_VALUE / 2)) + LINE_SLACK_MS)
    // One step back is a background voice, which a file writes after or before the line it sounds under.
    val stepsBack = wordStarts.zipWithNext().count { (word, next) -> next < word - ORDER_SLACK_MS }
    return wordStarts.all { it in allowed } && stepsBack <= 1
}

/** Null when the line is too short to tell. */
private fun TimedLine.isSharedOut(): Boolean? {
    val marks = if (wordStarts.size <= MIN_GAPS && endMs != null) wordStarts + endMs else wordStarts
    val gaps = marks.zipWithNext { word, next -> next - word }
    if (gaps.size < MIN_GAPS) return null
    return gaps.all { it > 0 && abs(it - gaps.first()) <= ROUNDING_MS }
}

private fun String.withoutStamps(): String {
    val line = StringBuilder()
    for (word in split(STAMP).map { it.trim() }.filter { it.isNotEmpty() }) {
        if (line.isNotEmpty() && !(line.last().isWrittenWithoutSpaces() && word.first().isWrittenWithoutSpaces())) line.append(' ')
        line.append(word)
    }
    return line.toString()
}
