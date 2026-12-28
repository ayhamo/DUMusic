/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.test.Test
import kotlin.test.assertEquals

class ForkV2PlayingTest {
    /** The players clear it at every position update while no mix is possible; each change makes the overview read again. */
    @Test
    fun clearingNothingIsNoChange() {
        ForkV2Playing.now = null
        val before = ForkV2Playing.changes.value
        repeat(3) { ForkV2Playing.now = null }
        assertEquals(before, ForkV2Playing.changes.value)
    }
}
