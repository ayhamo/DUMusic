/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.test.Test
import kotlin.test.assertEquals

class ForkLoudnessTest {
    @Test
    fun `a loud song is turned down by its own figure`() {
        assertEquals(-7.5f, ForkLoudness.gainDb(7.5f))
    }

    @Test
    fun `a quiet or unknown song is left alone`() {
        assertEquals(0f, ForkLoudness.gainDb(-6f))
        assertEquals(0f, ForkLoudness.gainDb(null))
        assertEquals(0f, ForkLoudness.gainDb(Float.NaN))
    }

    @Test
    fun `the cut has a limit`() {
        assertEquals(-ForkLoudness.MAX_CUT_DB, ForkLoudness.gainDb(40f))
    }
}
