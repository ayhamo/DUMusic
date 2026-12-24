/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

/** Settings of the user's own music, stored like [ForkPrefs]. All are off until the user changes them. */
object OwnPrefs {
    /** Fetch what is kept offline on mobile data too, not only on Wi-Fi. */
    const val KEEP_ON_MOBILE = "fork_own_keep_on_mobile"

    /** Fetch the next songs whole before their turn. */
    const val LOAD_AHEAD = "fork_own_load_ahead"

    /** Bit rate (kbit/s) a server converts to on mobile data; none for the original. */
    const val MOBILE_QUALITY = "fork_own_mobile_quality"

    /** Save the queue on the server, and offer to go on with what another device saved there. */
    const val CONTINUE_ELSEWHERE = "fork_own_continue_elsewhere"
}
