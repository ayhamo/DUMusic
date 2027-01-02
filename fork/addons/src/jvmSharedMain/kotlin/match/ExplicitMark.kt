/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.match

import org.simpmusic.fork.addons.protocol.SearchRow

/** Whether a row is the explicit or the censored release (rulebook §7, "Explicit"). */
internal object ExplicitMark {
    private val ASIDE = Regex("""[(\[]([^()\[\]]*)[)\]]|[$WS]+[-–—|]+[$WS]+([^()\[\]]*)""")

    /** An aside made of other words too is about something else: "(Clean Bandit Remix)". */
    private val WORDS = setOf("clean", "explicit", "version", "edit", "edition", "album", "single", "radio", "lyrics", "content")

    /** Null when nothing says it. The flag comes last: many addons send `false` for what they don't know. */
    fun of(row: SearchRow): Boolean? = said(row.title) ?: said(row.album.orEmpty()) ?: row.explicit

    /** The words alone, without the flag. */
    fun saysClean(title: String, album: String?): Boolean = (said(title) ?: said(album.orEmpty())) == false

    private fun said(text: String): Boolean? {
        val words = ASIDE.findAll(TextFold.normalize(text))
            .map { TextFold.words(it.groupValues[1].ifEmpty { it.groupValues[2] }) }
            .filter(WORDS::containsAll)
            .flatten()
            .toSet()
        return if ("clean" in words) false else true.takeIf { "explicit" in words }
    }
}
