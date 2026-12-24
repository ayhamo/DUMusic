/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the mix is dropped because the user sought in the outgoing song, and when that song has just ended. */
class SoughtTest {
    @Test
    fun aSongThatHasEndedIsNotSought() {
        // in step, within some ms
        assertFalse(sought(100.0, 100.05, 200.0))
        // sought on or back, also to the very start and near the end
        assertTrue(sought(130.0, 100.0, 200.0))
        assertTrue(sought(0.0, 100.0, 200.0))
        assertTrue(sought(50.0, 199.8, 200.0))
        // over: its player is nowhere, while the mix plays on past the end
        assertFalse(sought(0.0, 199.9, 200.0))
        assertFalse(sought(0.0, 206.0, 200.0))
    }
}
