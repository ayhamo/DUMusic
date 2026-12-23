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
package fork.analysis

import com.maxrave.domain.fork.SavedLine
import com.maxrave.domain.fork.SavedLyrics
import fork.automix.plan.ForkV2Sung
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Tells the planner where a song is sung, from its saved lyrics; without them its measured voice decides. */
object SungLyrics {
    /** Call it before a plan with [id]. [title] and [artist] tell the song's credits apart from what is sung. */
    suspend fun learn(id: String, title: String, artist: String) {
        try {
            val read = SavedLyrics.read ?: return
            val lines = read(id).orEmpty()
            val shapes = withContext(Dispatchers.Default) { ForkV2Sung.fromLines(sung(lines, title, artist)) }
            ForkV2Sung.remember(id, ForkV2Sung.sungSpansFromLines(shapes).takeIf { it.isNotEmpty() }, ForkV2Sung.loopSpansFromLines(shapes).takeIf { it.isNotEmpty() })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // planned without them
        }
    }

    /** The sung lines; none when too few have a time to be synced lyrics. */
    internal fun sung(lines: List<SavedLine>, title: String, artist: String): List<ForkV2Sung.Line> {
        if (lines.count { it.startMs > 0 } < FEWEST_LINES) return emptyList()
        return lines.map(::line).filterNot { notSung(it.text, title, artist) }
    }

    private fun line(l: SavedLine): ForkV2Sung.Line {
        val end = l.endMs?.takeIf { it > l.startMs }
        val stamps = STAMP.findAll(l.words).toList()
        val words =
            stamps.mapIndexedNotNull { i, stamp ->
                val next = stamps.getOrNull(i + 1)
                if (l.words.substring(stamp.range.last + 1, next?.range?.first ?: l.words.length).isBlank()) return@mapIndexedNotNull null
                val from = ms(stamp)
                longArrayOf(from, next?.let(::ms) ?: end ?: (from + LAST_WORD_MS))
            }
        return ForkV2Sung.Line(l.startMs, end, l.words.replace(STAMP, " ").trim(), words)
    }

    private fun ms(stamp: MatchResult): Long {
        val (minutes, seconds, part) = stamp.destructured
        return minutes.toLong() * 60_000 + seconds.toLong() * 1000 + part.padEnd(3, '0').toLong()
    }

    /** A line with a time that nobody sings: a note sign, the song's own name, or who wrote it. */
    private fun notSung(text: String, title: String, artist: String): Boolean {
        if (text.none { it.isLetterOrDigit() } || CREDIT.containsMatchIn(text)) return true
        val plain = plain(text)
        val names = listOf(title, artist).map(::plain).filter { it.isNotEmpty() }
        return plain in names || (names.size == 2 && names.all { it in plain })
    }

    private fun plain(x: String) = Normalizer.normalize(x.lowercase(), Normalizer.Form.NFKD).replace(ACCENTS, "").replace(NOT_A_WORD, " ").trim()

    private const val FEWEST_LINES = 4
    private const val LAST_WORD_MS = 500L
    private val STAMP = Regex("<(\\d{2}):(\\d{2})\\.(\\d{2,3})>")
    private val ACCENTS = Regex("[\\u0300-\\u036f]")
    private val NOT_A_WORD = Regex("[^\\p{L}\\p{N}]+")
    private val CREDIT =
        Regex(
            "^\\s*(?:prod\\.\\s|(?:\u4f5c\u8bcd|\u4f5c\u8a5e|\u4f5c\u66f2|\u7f16\u66f2|\u7de8\u66f2|\u8bcd|\u8a5e|\u66f2|\u5236\u4f5c\u4eba|\u88fd\u4f5c\u4eba|" +
                "lyrics?|lyricist|written|writers?|words|music|composed|composer|arranged|arranger|produced|producers?|mixed|mastered)" +
                "\\s*(?:by\\b|[:\uff1a]|\\s-\\s))",
            RegexOption.IGNORE_CASE,
        )
}
