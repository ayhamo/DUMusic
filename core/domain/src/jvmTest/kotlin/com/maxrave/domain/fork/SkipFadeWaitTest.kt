/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkipFadeWaitTest {
    @Test
    fun `a blend waits for a song that loads, but not for long`() =
        runBlocking {
            assertTrue(SkipFade.loads { false })
            var looks = 0
            assertTrue(SkipFade.loads { ++looks < 3 })
            assertFalse(SkipFade.loads(mostMs = 120) { true })
        }

    @Test
    fun `after the wait it is no longer than what is left`() {
        assertEquals(5000, SkipFade.fits(5000, 100_000, 200_000, 1f))
        assertEquals(3000, SkipFade.fits(5000, 197_000, 200_000, 1f))
        assertEquals(1500, SkipFade.fits(5000, 197_000, 200_000, 2f))
        assertEquals(1000, SkipFade.fits(5000, 200_000, 200_000, 1f))
        assertEquals(5000, SkipFade.fits(5000, 0, -1, 1f))
    }
}
