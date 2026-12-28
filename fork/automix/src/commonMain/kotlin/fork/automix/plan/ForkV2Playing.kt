/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The mix the player has planned for the playing song, or is in: an edit made during it is for the next time. */
object ForkV2Playing {
    class Mix(val fromId: String, val toId: String, val transition: ForkV2Transition, val saved: ForkV2MixOverride?) {
        private val made = edits()

        /** An edit, or another speed, has come since it was planned. */
        val outdated: Boolean get() = made != edits()

        private fun edits() = "${ForkV2OverrideStore.changes.value}#${ForkSongSpeed.key(fromId, toId)}"

        /** The mix second (as [ForkV2Mix] counts them) that is heard now; the player sets it with [heard]. */
        @Volatile
        var second: () -> Double? = { null }

        /** It is what is heard. */
        @Volatile
        var heard = false
    }

    private val _changes = MutableStateFlow(0)

    /** Goes up when [now] is another one. */
    val changes: StateFlow<Int> = _changes.asStateFlow()

    @Volatile
    var now: Mix? = null
        set(value) {
            if (field === value) return // cleared at every position update while no mix is possible
            field = value
            _changes.update { it + 1 }
        }
}
