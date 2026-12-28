/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.concurrent.Volatile

/** The mix the player has planned for the playing song, or is in: an edit made during it is for the next time. */
object ForkV2Playing {
    class Mix(val fromId: String, val toId: String, val transition: ForkV2Transition, val saved: ForkV2MixOverride?) {
        /** It is what is heard. */
        @Volatile
        var heard = false
    }

    @Volatile
    var now: Mix? = null
}
