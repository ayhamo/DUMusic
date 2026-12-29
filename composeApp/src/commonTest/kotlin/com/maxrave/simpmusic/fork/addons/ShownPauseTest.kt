/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.addons

import com.maxrave.domain.fork.addons.AddonPause
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShownPauseTest {
    @Test
    fun aPauseChangesOnceAMinute() {
        val pause = AddonPause("busy", untilMs = 300_000)
        assertEquals("busy" to 5L, shownPause(pause, 0))
        assertEquals(shownPause(pause, 0), shownPause(pause, 1_000))
        assertEquals("busy" to 4L, shownPause(pause, 60_000))
        assertNull(shownPause(null, 0))
    }
}
