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
