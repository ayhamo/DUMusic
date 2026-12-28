/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.math.abs

/**
 * Whether a search hit is the very song, for the moving picture behind the player. Stricter than the lyrics' match:
 * wrong lyrics can be changed by hand, but a wrong picture just plays.
 * The Spotify rule follows Metrolist's DirectCanvasProvider (GPL-3.0), changed for DUMusic, 2026.
 */
object CanvasMatch {
    private const val SPOTIFY_SLACK_MS = 10_000L
    private const val APPLE_SLACK_MS = 5_000L
    private val NOISE = setOf("feat", "ft", "featuring", "official", "video", "audio")
    private val ARTIST_SPLIT = Regex("""\s*[,&]\s*|\s+(×|x|with)\s+|\s*\b(featuring|feat|ft)\b\.?\s*""", RegexOption.IGNORE_CASE)

    /** A bracket with nothing in it but words YouTube uploaders add. */
    private val VIDEO_TAGS =
        """(official|audio|video|music|videoclip|clip|lyrics?|visuali[sz]er|hd|hq|4k|mv|m/v)""".let {
            Regex("""\s*(\(\s*$it(\s+$it)*\s*\)|\[\s*$it(\s+$it)*\s*])""", RegexOption.IGNORE_CASE)
        }

    /** A song as one side knows it. Null, blank or 0 means not known, and is then not checked. */
    data class Song(
        val title: String,
        val artists: String,
        val primaryArtist: String? = null,
        val album: String? = null,
        val durationMs: Long? = null,
    )

    fun spotify(
        wanted: Song,
        hit: Song,
    ): Boolean {
        val artists = words(wanted.artists)
        if (artists.isEmpty()) return false
        val primary = words(wanted.primaryArtist)
        val sameArtists = artists == words(hit.artists) || (primary.isNotEmpty() && primary == words(hit.primaryArtist))
        return sameArtists &&
            similarity(wanted.title, hit.title) >= 0.75 &&
            near(wanted.durationMs, hit.durationMs, SPOTIFY_SLACK_MS) &&
            (wanted.album.isNullOrBlank() || hit.album.isNullOrBlank() || similarity(wanted.album, hit.album) >= 0.5)
    }

    /** Another edit, or another song under the same name, has another length. */
    fun appleLength(
        wantedMs: Long?,
        hitMs: Long?,
    ): Boolean = near(wantedMs, hitMs, APPLE_SLACK_MS)

    /** The first name in an artist line. */
    fun primaryArtist(artists: String): String = artists.split(ARTIST_SPLIT).first().trim()

    /** A song's title without "(Official Video)" and the like. One that is nothing else stays as it is. */
    fun withoutVideoTags(title: String): String = title.replace(VIDEO_TAGS, "").trim().ifEmpty { title }

    /** Only Spotify's own media host over https is played. */
    fun trustedSpotifyMedia(url: String?): Boolean {
        val scheme = "https://"
        if (url == null || !url.startsWith(scheme, ignoreCase = true)) return false
        val authority = url.drop(scheme.length).takeWhile { it != '/' && it != '?' && it != '#' && it != '\\' }.lowercase()
        if ('@' in authority) return false
        val host = authority.removeSuffix(":443")
        return host == "scdn.co" || host.endsWith(".scdn.co")
    }

    private fun near(
        a: Long?,
        b: Long?,
        slackMs: Long,
    ): Boolean = a == null || b == null || a <= 0 || b <= 0 || abs(a - b) <= slackMs

    /** Shared words over the larger set. */
    private fun similarity(
        a: String?,
        b: String?,
    ): Double {
        val x = words(a)
        val y = words(b)
        return if (x.isEmpty() || y.isEmpty()) 0.0 else x.intersect(y).size / maxOf(x.size, y.size).toDouble()
    }

    private fun words(text: String?): Set<String> {
        val folded = text.orEmpty().lowercase().mapNotNull(::withoutAccent).joinToString("")
        return folded.split(NOT_A_WORD).filter { it.isNotEmpty() && it !in NOISE }.toSet()
    }

    private val NOT_A_WORD = Regex("""[^\p{L}\p{M}\p{N}]+""")

    /** Null for a combining accent. */
    private fun withoutAccent(char: Char): Char? = if (char in '\u0300'..'\u036F') null else PLAIN[char] ?: char

    /** Kotlin's common library can't decompose letters, so the Latin ones are listed. */
    private val PLAIN: Map<Char, Char> =
        listOf(
            'a' to "àáâãäåāăąǎạảấầẩẫậắằẳẵặ",
            'c' to "çćĉċč",
            'd' to "ď",
            'e' to "èéêëēĕėęěẹẻẽếềểễệ",
            'g' to "ĝğġģ",
            'h' to "ĥ",
            'i' to "ìíîïĩīĭįǐỉị",
            'j' to "ĵ",
            'k' to "ķ",
            'l' to "ĺļľ",
            'n' to "ñńņňǹ",
            'o' to "òóôõöōŏőơǒọỏốồổỗộớờởỡợ",
            'r' to "ŕŗř",
            's' to "śŝşšș",
            't' to "ţťț",
            'u' to "ùúûüũūŭůűųưǔụủứừửữự",
            'w' to "ŵ",
            'y' to "ýÿŷỳỵỷỹ",
            'z' to "źżž",
        ).flatMap { (plain, accented) -> accented.map { it to plain } }.toMap()
}
