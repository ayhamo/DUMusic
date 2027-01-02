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

/** The guests a title names, "(feat. …)": another singer on the same song (rulebook §7, "Guests"). */
internal object Guests {
    private val IN_BRACKETS = Regex("""[(\[][$WS]*(?:feat|ft|featuring|with)$EDGE\.?([^()\[\]]*)""")

    // "with" in the open is a word of the title: "Stay With Me".
    private val OPEN = Regex("""[$WS](?:feat|ft|featuring)$EDGE\.?([^()\[\]]*)""")
    private val TAIL = Regex("[$WS]+[-–—|]+[$WS]+.*")

    /** Whether one side's title names a guest that the other side has neither in its title nor in its credit. */
    fun differ(song: Song, row: SearchRow): Boolean {
        val wanted = of(song.title)
        val got = of(row.title)
        return got.any { !ArtistCredit.isIn(it, wanted + ArtistCredit.names(song.artist)) } ||
            wanted.any { !ArtistCredit.isIn(it, got + ArtistCredit.names(row.artist)) }
    }

    private fun of(title: String): Set<List<String>> {
        val text = TextFold.normalize(title)
        return (IN_BRACKETS.findAll(text) + OPEN.findAll(text)).flatMapTo(HashSet()) { ArtistCredit.names(it.groupValues[1].replace(TAIL, "")) }
    }
}
