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
