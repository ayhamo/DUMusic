/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.automix

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandOverTest {
    @Test
    fun aPlayerThatRanOnMutedGoesBack() {
        assertEquals(41.5, backTo(heardSec = 41.5, playerSec = 44.0)!!, 0.0)
        assertNull("still where it was sent", backTo(41.5, 41.5))
        assertNull("within the fade", backTo(41.5, 41.6))
    }

    @Test
    fun aPausedMixDoesNotOpenAFailedSongAgain() {
        val long = 2_000_000_000L
        assertTrue(opensAgain(failed = true, playing = true, sinceNanos = long))
        assertFalse(opensAgain(failed = true, playing = false, sinceNanos = long))
        assertFalse(opensAgain(failed = false, playing = true, sinceNanos = long))
        assertFalse("just tried", opensAgain(failed = true, playing = true, sinceNanos = 1_000_000_000L))
    }
}
