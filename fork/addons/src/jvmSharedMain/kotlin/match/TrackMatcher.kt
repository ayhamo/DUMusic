/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match

import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.protocol.SearchRow
import kotlin.math.abs
import kotlin.math.roundToLong


/** Whether an addon's row is the same recording as a song (rulebook §7), and how surely. */
internal object TrackMatcher {
    private val MARK = Regex("""\p{M}""")
    private const val BASE = 100
    /** A match the length vouched for, not the credit: any row with a shared artist beats it. */
    private const val CREDITS_DISAGREE = -30
    private const val CREDIT_OVERRIDE_SEC = 2
    private const val LENGTH_TIGHT = 40
    private const val LENGTH_LOOSE = 15
    private const val LENGTH_TIGHT_SEC = 3
    private const val LENGTH_LIMIT_SEC = 30
    /** A music video's intro and outro, allowed only with a shared artist. */
    private const val VIDEO_LENGTH_LIMIT_SEC = 90
    private const val ALBUM_EXACT = 35
    private const val EXPLICIT_EXACT = 20
    private const val CONTEXT_SHARED = 20

    private val BRACKETED = Regex("""[(\[]([^()\[\]]*)[)\]]""")

    /** The rows that are [song], surest first. Between equals other guests go last, then a censored one; then the addon's order. */
    fun ranked(rows: List<SearchRow>, song: Song): List<SearchRow> {
        val scored = rows.mapNotNull { row -> score(row, song)?.let { row to it } }
        // With the right artist in the answer there is no reason to keep someone else's.
        val credited = scored.filter { (row, _) -> ArtistCredit.score(song.artist, row.artist) != null }
        val wantsClean = ExplicitMark.saysClean(song.title, album = null)
        val order = compareByDescending<Pair<SearchRow, Int>> { it.second }
            .thenBy { (row, _) -> Guests.differ(song, row) }
            .thenBy { (row, _) -> ExplicitMark.saysClean(row.title, row.album) != wantsClean }
        return credited.ifEmpty { scored }.sortedWith(order).map { it.first }
    }

    /** The row's points, or null when it is another recording. */
    fun score(row: SearchRow, song: Song): Int? {
        val wanted = TitleParser.parse(song.title, song.artist, other = row.title)
        val got = TitleParser.parse(row.title, row.artist, named = "${song.title} ${song.artist}", other = song.title)
        val mashup = Mashup.isMashup(song.title, song.artist) || Mashup.isMashup(row.title, row.artist)
        if (!sameTitle(wanted, got, mashup)) return null

        // A take named on the album counts when it is the one asked for, or when it says there is no voice.
        val albumTakes = MatchWords.takes(row.album?.takeIf { it.isNotBlank() }?.let { TitleParser.parse(it).versions }.orEmpty())
        val wantedTakes = MatchWords.takes(wanted.versions)
        val takes = MatchWords.takes(got.versions) + (albumTakes intersect MatchWords.NOVOCAL_TAKES) + (albumTakes intersect wantedTakes)
        if (wantedTakes != takes) return null

        val drift = drift(song, row)
        val credit = ArtistCredit.score(song.artist, row.artist)
        val length = lengthScore(drift, sharedArtist = credit != null) ?: return null
        // Catalogues credit one master to different people (the composer, the singer). Only the same
        // title and the same length to the second can stand in for a shared name.
        val artist = credit
            ?: CREDITS_DISAGREE.takeIf { !song.isVideo && !mashup && drift != null && drift <= CREDIT_OVERRIDE_SEC }
            ?: return null
        // A preference only: what is marked is often wrong, or missing.
        val explicit = if (song.explicit != null && song.explicit == ExplicitMark.of(row)) EXPLICIT_EXACT else 0
        val album = albumKey(song.album).let { if (it != null && it == albumKey(row.album)) ALBUM_EXACT else 0 }
        val context = if (wanted.context.any { it in got.context }) CONTEXT_SHARED else 0
        return BASE + artist + length + album + explicit + context
    }

    /** Marks sit on a letter and are none themselves. */
    private fun lettersIn(core: String) = core.replace(MARK, "").let { it.codePointCount(0, it.length) }

    private fun sameTitle(wanted: TitleParts, got: TitleParts, mashup: Boolean): Boolean {
        val a = wanted.core
        val b = got.core
        return when {
            a.isBlank() || b.isBlank() -> false
            a == b || Romaji.of(a) == Romaji.of(b) || isTranslation(wanted, got) -> true
            mashup || lettersIn(a) <= 3 || lettersIn(b) <= 3 -> false
            else -> a.contains(b) || b.contains(a)
        }
    }

    /** One title in CJK, the other in Latin, and one's whole aside is the other's title: "東京 (Tōkyō)". */
    private fun isTranslation(wanted: TitleParts, got: TitleParts): Boolean {
        fun cjkOnly(t: TitleParts) = TextFold.hasCjk(t.core) && !TitleParser.hasFilingLatin(t.core)
        fun latin(t: TitleParts) = TitleParser.hasFilingLatin(t.core)
        if (!(cjkOnly(wanted) && latin(got)) && !(cjkOnly(got) && latin(wanted))) return false
        fun aside(t: TitleParts) = TextFold.foldLatin(t.context.joinToString(""))
        return aside(wanted) == got.core || aside(got) == wanted.core
    }

    private fun drift(song: Song, row: SearchRow): Double? {
        val wanted = song.durationSec?.takeIf { it > 0 } ?: return null
        val got = row.durationSec?.takeIf { it > 0 } ?: return null
        // Whole seconds, as the rulebook's own matcher counts them.
        return abs(wanted - got.roundToLong())
    }

    private fun lengthScore(drift: Double?, sharedArtist: Boolean): Int? = when {
        drift == null -> 0
        drift <= LENGTH_TIGHT_SEC -> LENGTH_TIGHT
        drift <= LENGTH_LIMIT_SEC -> LENGTH_LOOSE
        sharedArtist && drift <= VIDEO_LENGTH_LIMIT_SEC -> 0
        else -> null
    }

    private fun albumKey(album: String?): String? {
        var text = TextFold.normalize(album.orEmpty())
        repeat(3) { text = BRACKETED.replace(text, " ") }
        return TextFold.words(text).filter { it !in MatchWords.ALBUM_NOISE_WORDS }.joinToString("").ifEmpty { null }
    }
}
