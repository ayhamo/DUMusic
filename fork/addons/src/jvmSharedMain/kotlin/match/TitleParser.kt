/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match


/** A title split into what identifies the recording and what is the listing's packaging. */
internal data class TitleParts(
    val words: List<String>,
    /** [words] joined and folded: what titles are compared on. */
    val core: String,
    /** Marks of a different take: remix, live, acoustic. */
    val versions: Set<String>,
    /** Words dropped with the packaging: a hint for the score, never a veto. */
    val context: Set<String>,
)

internal object TitleParser {
    private const val PASSES = 3
    private val BRACKETED = Regex("""[(\[]([^()\[\]]*)[)\]]""")
    private val DASH = Regex("[$WS]+[-–—|]+[$WS]+")
    private val FEATURING = Regex("$EDGE(feat|ft|featuring|with)$EDGE.*")
    // Portuguese "part. Clara Lima" is a guest credit; "Part of Me", "Part. 2" and "Part II" are titles.
    private val PT_FEATURING = Regex(
        """${EDGE}part\.[$WS]+(?!(?:[0-9]|[ivx]+$EDGE))[^)\]]*[)\]]?|${EDGE}part[$WS]+(?:esp\.?|especial)$EDGE[^)\]]*[)\]]?""",
    )
    private val LATIN = Regex("[a-z0-9]")
    // ASCII punctuation written out: Android's \p{Punct} is Unicode's.
    private val CJK_CORE_STRIP = Regex("""[$WS!-/:-@\[-`\{-~・～〜ー]+""")

    /** @param named, other the other side's credit and title, see [CreditVersion]. */
    fun parse(raw: String, artist: String = "", named: String? = null, other: String? = null): TitleParts {
        val versions = sortedSetOf<String>()
        val context = mutableSetOf<String>()
        var text = TextFold.normalize(raw).replace(PT_FEATURING, " ")

        // Bracketed asides, innermost first.
        repeat(PASSES) {
            text = BRACKETED.replace(text) { match ->
                val aside = match.groupValues[1]
                if (!CreditVersion.isCredit(aside, artist, named, other)) classify(aside, versions, context)
                " "
            }
        }
        // A title cut mid-aside: the open bracket takes the rest with it.
        text.indexOfFirst { it == '(' || it == '[' }.takeIf { it >= 0 }?.let { open ->
            classify(text.substring(open), versions, context)
            text = text.substring(0, open)
        }

        // " - " and "|" tails. The head is the title, unless it is only the artist, or it has no Latin
        // and the tail does ("第ゼロ感 - Dai Zero Kan"): catalogues file that one under the tail.
        repeat(PASSES) {
            val dash = DASH.find(text) ?: return@repeat
            val head = text.substring(0, dash.range.first)
            val tail = text.substring(dash.range.last + 1)
            val tailIsTitle = ArtistCredit.isName(head, artist) ||
                (!hasFilingLatin(head) && hasFilingLatin(tail) && !ArtistCredit.isName(tail, artist))
            classify(if (tailIsTitle) head else tail, versions, context)
            text = if (tailIsTitle) tail else head
        }
        text = text.replace(FEATURING, " ")

        var words = TextFold.words(text).filter { it !in MatchWords.JOINING_WORDS }
        while (words.size > 1) {
            val last = words.last()
            if (last in MatchWords.TRAILING_TAKES) versions += last else if (last !in MatchWords.TRAILING_NOISE) break
            words = words.dropLast(1)
        }
        // CJK titles have no spaces between words: the characters as they stand.
        val core = if (TextFold.hasCjk(text)) text.replace(CJK_CORE_STRIP, "") else TextFold.foldLatin(words.joinToString(""))
        return TitleParts(words, core, versions, context)
    }

    /** The title as a catalogue would file it: packaging off, version marks kept. */
    fun searchable(title: String, artist: String = ""): String =
        parse(title, artist).let { (it.words + it.versions).joinToString(" ") }

    private fun classify(segment: String, versions: MutableSet<String>, context: MutableSet<String>) {
        val words = TextFold.words(segment)
        if (words.isEmpty() || words.joinToString("") in MatchWords.NEUTRAL_SEGMENTS) return
        val marks = words.filter { it in MatchWords.VERSION_WORDS }
        if (marks.isNotEmpty()) versions += marks
        else context += words.filter { (it.length > 2 || TextFold.hasCjk(it)) && it !in MatchWords.NOISE_WORDS }
    }

    /** Whether [text] holds Latin that names a song, more than a take mark or packaging. */
    fun hasFilingLatin(text: String): Boolean = TextFold.words(text).any {
        LATIN.containsMatchIn(it) && it !in MatchWords.VERSION_WORDS && it !in MatchWords.NOISE_WORDS &&
            it !in MatchWords.TRAILING_NOISE && it !in MatchWords.JOINING_WORDS
    }

    /** Both spellings of "コイコガレ - koikogare"; empty unless the sides spell the same word. */
    fun scriptMates(raw: String): List<String> {
        val text = TextFold.normalize(raw)
        val dash = DASH.find(text) ?: return emptyList()
        val head = searchable(text.substring(0, dash.range.first))
        val tail = searchable(text.substring(dash.range.last + 1))
        if (head.isBlank() || tail.isBlank() || head == tail) return emptyList()
        return if (Romaji.of(head) == tail || Romaji.of(tail) == head) listOf(head, tail) else emptyList()
    }
}
