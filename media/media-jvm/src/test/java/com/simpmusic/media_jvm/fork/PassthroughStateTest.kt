/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork

import com.simpmusic.media_jvm.fork.PassthroughState.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PassthroughStateTest {
    private val state = PassthroughState()

    @Test
    fun `an ordinary song is decoded`() {
        state.claim()
        assertEquals(Decision.DECODE, state.onFileOpened("opus", 1f))
        assertEquals(Decision.DECODE, state.onFileOpened(null, 1f))
        assertFalse(state.isOn)
    }

    @Test
    fun `a Dolby song that is wanted now is passed through`() {
        assertTrue(state.claim())
        assertEquals(Decision.PASS, state.onFileOpened("eac3", 1f))
        assertFalse(state.onOutputOpened("spdif-eac3"))
        assertTrue(state.isOn)
    }

    @Test
    fun `a Dolby song loaded ahead is held back and cannot be claimed`() {
        assertEquals(Decision.HOLD_BACK, state.onFileOpened("ac3", 1f))
        assertFalse(state.claim())
        assertFalse(state.isOn)
    }

    @Test
    fun `an output that refuses the stream ends the passthrough`() {
        state.claim()
        state.onFileOpened("eac3", 1f)
        assertFalse(state.onOutputOpened(null))
        assertTrue(state.onOutputOpened("float"))
        assertFalse(state.isOn)
    }

    @Test
    fun `at another speed the song is decoded`() {
        state.claim()
        assertEquals(Decision.DECODE, state.onFileOpened("eac3", 1.25f))
    }
}
