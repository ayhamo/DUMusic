/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.fork.DrawingChange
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
        assertEquals(TransitionChange.Late(2.5), change(TransitionPart.LATE, "2.5"))
        assertEquals(TransitionChange.Unplace, change(TransitionPart.UNPLACE))
        assertEquals(400, assertThrows(HttpFailure::class.java) { change(TransitionPart.LATE, "NaN") }.status.value)
        for (part in listOf(TransitionPart.PRESET, TransitionPart.BARS, TransitionPart.BEAT_MATCH, TransitionPart.SHAPE, TransitionPart.LOCK)) {
            assertEquals(400, assertThrows(HttpFailure::class.java) { change(part, "7") }.status.value)
        }
    }

    @Test
    fun aDrawingStepNeedsWhatItIsAbout() {
        fun step(step: DrawingStep, curve: String? = "gain", index: Int? = null, points: List<DrawnPointDto>? = null, start: Double? = null, length: Double? = null) =
            DrawTransitionDto("a", "b", step, curve, true, index, points, start, length).toChange()
        assertEquals(DrawingChange.Start("volume"), step(DrawingStep.START, "volume"))
        assertEquals(DrawingChange.Line("gain", true, listOf(1.0 to 0.5)), step(DrawingStep.LINE, points = listOf(DrawnPointDto(1.0, 0.5))))
        assertEquals(DrawingChange.Delete("gain", true, 2), step(DrawingStep.DELETE, index = 2))
        assertEquals(DrawingChange.Repeat("gain", 0.0, 4.0), step(DrawingStep.REPEAT, start = 0.0, length = 4.0))
        assertEquals(DrawingChange.Undo, step(DrawingStep.UNDO, null))
        for (without in listOf(DrawingStep.LINE, DrawingStep.DELETE, DrawingStep.REPEAT)) {
            assertEquals(400, assertThrows(HttpFailure::class.java) { step(without) }.status.value)
        }
    }
}
