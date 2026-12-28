/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerClockTest {
    @Test
    fun `only a player that raises the sample rate reads late`() {
        assertEquals(0.00098, clockLateSec(44_100.0, 48_000.0), 1e-6)
        assertEquals(0.0, clockLateSec(48_000.0, 48_000.0), 0.0)
        assertEquals(0.0, clockLateSec(48_000.0, 44_100.0), 0.0)
        assertEquals(0.0, clockLateSec(0.0, 48_000.0), 0.0) // not open yet
    }
}
