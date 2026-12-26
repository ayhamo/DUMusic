/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.fork.addons.AddonPause
import kotlin.test.Test
import kotlin.test.assertEquals

class AddonNumbersTest {
    @Test
    fun aPauseIsShownInWholeMinutesAndNeverAsNone() {
        val pause = AddonPause("busy", untilMs = 120_000)
        assertEquals(2, pause.minutesLeft(0))
        assertEquals(2, pause.minutesLeft(59_999))
        assertEquals(1, pause.minutesLeft(60_000))
        assertEquals(1, pause.minutesLeft(500_000))
    }
}
