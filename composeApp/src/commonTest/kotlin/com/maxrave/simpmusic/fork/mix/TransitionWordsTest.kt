/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import com.maxrave.domain.fork.MixImport
import com.maxrave.domain.fork.MoveHeld
import com.maxrave.domain.fork.QueueAnalysis
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.automix_ov_at_bar
import simpmusic.composeapp.generated.resources.automix_ov_held_nudges
import simpmusic.composeapp.generated.resources.automix_ov_imported
import simpmusic.composeapp.generated.resources.automix_ov_kept_mine
import simpmusic.composeapp.generated.resources.automix_ov_live
import simpmusic.composeapp.generated.resources.automix_ov_no_loop
import simpmusic.composeapp.generated.resources.automix_ov_places
import simpmusic.composeapp.generated.resources.automix_ov_queue_done
import simpmusic.composeapp.generated.resources.transition_bpm
import simpmusic.composeapp.generated.resources.transition_bpm_change

class TransitionWordsTest {
    private fun parts(said: Said?) = (said as Said.Joined).parts

    @Test
    fun aPlaceIsToldToTheTenthOrTheMillisecond() {
        assertEquals("3:12.4", place(192.44))
        assertEquals("1:00.0", place(59.96))
        assertEquals("0:00.0", place(-1.0))
        assertEquals("3:12.440", place(192.44, toTheMs = true))
        assertEquals("1:00.000", place(59.9996, toTheMs = true))
        assertEquals("3:12", minutes(192.4))
    }

    @Test
    fun aMixOffTheBeatTellsNoTempoAndALoopBoth() {
        val one = say(Res.string.transition_bpm, 120)
        val both = say(Res.string.transition_bpm_change, 120, 120)
        assertTrue(one in parts(headline(aPicture())))
        assertTrue(both in parts(headline(aPicture(kind = "loop"))))
        for (kind in listOf("fade", "handover", "bridge")) {
            val said = parts(headline(aPicture(kind = kind, reason = "too far apart")))
            assertTrue(one !in said && both !in said)
            assertEquals(Said.Plain("too far apart"), said.last())
        }
    }

    @Test
    fun aDraggedSongCountsItsBarsFromItsFirst() {
        // the fourth beat of bar 51, whose next beat is in bar 52
        val picture = aPicture(fromSec = 101.5, from = aSide(bar = 51), to = aSide(bar = null))

        fun moved(by: Double) = places(picture, Moving(outgoing = true, by = by, held = null))

        fun expected(
            at: String,
            bar: Int,
        ) = say(Res.string.automix_ov_places, say(Res.string.automix_ov_at_bar, at, bar), Said.Plain("0:20.0"))
        assertEquals(expected("1:42.0", 52), moved(0.5))
        assertEquals(expected("1:41.0", 51), moved(-0.5))
        assertEquals(expected("1:41.5", 51), places(picture))
    }

    @Test
    fun aNudgeCanBeSeen() = assertNotEquals(nudged(aPicture()), nudged(aPicture(fromSec = 100.01)))

    @Test
    fun theMostPressingIsSaidFirst() {
        assertEquals(Said.Plain("why"), note(aPicture(reason = "why"), edited = false, heard = false))
        assertNotEquals(Said.Plain("why"), note(aPicture(reason = "why"), edited = true, heard = false))
        val warned = aPicture(reason = "why", warnings = listOf("too short"))
        assertEquals(Said.Plain("too short"), note(warned, edited = true, heard = false))
        assertEquals(say(Res.string.automix_ov_live), note(warned, edited = true, heard = true))
        val noLoop = aPicture(preset = "loop", noLoop = "singing", warnings = listOf("too short"))
        assertEquals(say(Res.string.automix_ov_no_loop, "singing"), note(noLoop, edited = true, heard = false))
    }

    @Test
    fun songsMoveOnlyWhereTheMixHasAWindow() {
        assertNull(windowOff(aPicture(), heard = false))
        assertNotNull(windowOff(aPicture(), heard = true))
        assertNotNull(windowOff(aPicture(kind = "loop"), heard = false))
        assertNotNull(windowOff(aPicture(preset = "none"), heard = false))
        assertNotNull(windowOff(aPicture(analysed = false), heard = false))
        assertEquals(say(Res.string.automix_ov_no_loop, "singing"), windowOff(aPicture(preset = "loop", noLoop = "singing"), heard = false))
        assertEquals(say(Res.string.automix_ov_held_nudges), held(MoveHeld.NUDGED_ENOUGH))
    }

    @Test
    fun theClockIsThereUntilTheMixIsOver() {
        assertNotNull(mixClock(-12.0, aPicture(), paused = false))
        assertNotEquals(mixClock(3.0, aPicture(), paused = false), mixClock(3.0, aPicture(), paused = true))
        assertNull(mixClock(16.1, aPicture(), paused = false))
        assertNull(mixClock(null, aPicture(), paused = false))
    }

    @Test
    fun theQueueTellsOnlyCountsThatAreNotZero() {
        val running = QueueAnalysis(QueueAnalysis.State.RUNNING, before = 3, now = 2, tooLong = 1, all = 12, most = 200)
        assertNull(analysed(running.copy(state = QueueAnalysis.State.IDLE)))
        val said = parts(analysed(running))
        assertEquals(say(Res.string.automix_ov_queue_done, 6, 12), said.first())
        assertEquals(4, said.size)
        assertEquals(5, parts(analysed(running.copy(waiting = true))).size)
        assertEquals(4, parts(analysed(running.copy(waiting = true, state = QueueAnalysis.State.FINISHED))).size)
        assertEquals(5, parts(analysed(running.copy(all = 200))).size)
    }

    @Test
    fun anImportTellsWhatWasReplacedAndWhatWasKept() {
        val file = MixImport(null, new = 2, same = 0, changes = listOf("change"), notes = emptyList(), songs = emptyList(), name = null, file = null)
        assertEquals(say(Res.string.automix_ov_imported, 3), became(file, replaced = true))
        assertEquals(listOf(say(Res.string.automix_ov_imported, 2), say(Res.string.automix_ov_kept_mine, 1)), parts(became(file, replaced = false)))
    }

    @Test
    fun aFileIsNamedAfterTheSongs() {
        assertEquals("nightdriveremix-نور.json", pairFile("Night Drive (Remix)", "نور"))
        assertEquals("song-${"long".repeat(6)}.json", pairFile("?!", "long ".repeat(40)))
    }

    @Test
    fun aNumberMayHaveAComma() {
        assertEquals(1.5, number(" 1,5 "))
        assertNull(number("-1"))
        assertNull(number("beat"))
        assertEquals("2", figure(2.0))
        assertEquals("0.25", figure(0.25))
    }
}
