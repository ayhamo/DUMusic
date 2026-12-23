/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.pick

/** A recording's international code: equal codes are the same recording, whatever the titles say. */
internal object Isrc {
    private val SHAPE = Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")

    /** The code in [text] without its separators, or null when there is none. */
    fun of(text: String?): String? =
        text?.uppercase()?.filter { it in 'A'..'Z' || it in '0'..'9' }?.takeIf(SHAPE::matches)
}
