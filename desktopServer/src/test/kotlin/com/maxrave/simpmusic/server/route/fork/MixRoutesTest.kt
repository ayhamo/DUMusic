/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.fork.TransitionChange
import com.maxrave.simpmusic.server.http.HttpFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class MixRoutesTest {
    private fun change(part: TransitionPart, value: String = "", lane: String? = null) = ChangeTransitionDto("a", "b", part, value, lane).toChange()

    @Test
    fun aChangeIsOneOfThoseThereAre() {
        assertEquals(TransitionChange.Preset("melt"), change(TransitionPart.PRESET, "melt"))
        assertEquals(TransitionChange.Bars(8), change(TransitionPart.BARS, "8"))
        assertEquals(TransitionChange.BeatMatch("glide"), change(TransitionPart.BEAT_MATCH, "glide"))
        assertEquals(TransitionChange.Shape("eq", "none"), change(TransitionPart.SHAPE, "none", "eq"))
        assertEquals(TransitionChange.Lock(false), change(TransitionPart.LOCK, "false"))
        assertEquals(TransitionChange.Reset, change(TransitionPart.RESET))
        for (part in listOf(TransitionPart.PRESET, TransitionPart.BARS, TransitionPart.BEAT_MATCH, TransitionPart.SHAPE, TransitionPart.LOCK)) {
            assertEquals(400, assertThrows(HttpFailure::class.java) { change(part, "7") }.status.value)
        }
    }
}
