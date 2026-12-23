/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match

/**
 * Whether a title is a mashup or medley (rulebook §7, "Mashups"). Its title holds whole titles of
 * other songs, so finding one of them inside it proves nothing. Taking a plain title for a mashup by
 * mistake only makes its match stricter.
 */
internal object Mashup {
    private val WORD = Regex("""(?:^|[^\p{L}\p{N}])(?:mash[$WS-]?ups?|medleys?)(?:$|[^\p{L}\p{N}])""")
    private val JOIN = Regex("""[$WS]+(?:x|×|vs\.?|/)[$WS]+""")
    private val BRACKETED = Regex("""[(\[]([^()\[\]]*)[)\]]""")
    private val DASH = Regex("[$WS]+[-–—|]+[$WS]+")

    fun isMashup(title: String, artist: String): Boolean {
        val text = TextFold.normalize(title)
        if (WORD.containsMatchIn(text)) return true
        var plain = text
        while (BRACKETED.containsMatchIn(plain)) plain = BRACKETED.replace(plain, " ")
        plain = plain.substringBefore('(').substringBefore('[')
        val credit = TextFold.foldLatin(TextFold.normalize(artist))
        fun isCredited(piece: String) = ArtistCredit.isName(TextFold.foldLatin(piece), credit)
        return plain.split(DASH).filterNot(::isCredited).any { part ->
            val pieces = part.split(JOIN).filter { TextFold.words(it).isNotEmpty() }
            // A piece that is the credited artist makes it a credit: "Sigala x Ella Eyre - Came Here For Love".
            pieces.size >= 2 && pieces.none(::isCredited)
        }
    }
}
