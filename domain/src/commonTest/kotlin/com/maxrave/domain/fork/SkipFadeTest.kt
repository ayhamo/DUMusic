/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.manager.DataStoreManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SkipFadeTest {
    @Test
    fun `uses the chosen length and a plain one for Automix`() {
        assertEquals(3000, SkipFade.durationMs(3000))
        assertEquals(5000, SkipFade.durationMs(DataStoreManager.CROSSFADE_DURATION_AUTO))
    }

    @Test
    fun `a song that ended or has no length is not blended out of`() {
        assertTrue(SkipFade.enoughLeft(positionMs = 60_000, lengthMs = 180_000))
        assertFalse(SkipFade.enoughLeft(positionMs = 180_000, lengthMs = 180_000))
        assertFalse(SkipFade.enoughLeft(positionMs = 0, lengthMs = 0))
    }
}
