/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.fork.MixOverview
import com.maxrave.domain.fork.MixesUnsaved
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionOverview
import com.maxrave.domain.fork.TransitionPicture
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

internal fun aSide(
    bar: Int? = 51,
    lateSec: Double = 0.0,
) = TransitionOverview.Side(
    low = floatArrayOf(0.5f),
    mid = floatArrayOf(0.5f),
    high = floatArrayOf(0.5f),
    curves = listOf(TransitionOverview.Curve("volume", floatArrayOf(1f, 0f))),
    rate = 1.0,
    bar = bar,
    firstBar = 0.0,
    barSec = 2.0,
    least = 80.0,
    most = 110.0,
    lateSec = lateSec,
)

internal fun drawnLine(
    curve: String,
    lane: String,
    byHand: Boolean = true,
) = TransitionOverview.Line(curve, lane, outgoing = true, points = listOf(0.0 to 1.0, 16.0 to 0.0), byHand = byHand)

internal fun aPicture(
    kind: String = "blend",
    preset: String = "auto",
    fromSec: Double = 100.0,
    from: TransitionOverview.Side = aSide(),
    to: TransitionOverview.Side = aSide(),
    lines: List<TransitionOverview.Line> = emptyList(),
    reason: String? = null,
    warnings: List<String> = emptyList(),
    noLoop: String? = null,
    heardFrom: Double = fromSec,
    buildUp: Boolean = false,
    analysed: Boolean = true,
) = TransitionPicture(
    kind = kind,
    bars = 8,
    fromBpm = 120.0,
    toBpm = 120.0,
    seconds = 16.0,
    fromSec = fromSec,
    toSec = 20.0,
    preset = preset,
    length = 0,
    beatMatch = "auto",
    locked = false,
    shapes = emptyList(),
    overview =
        TransitionOverview(
            start = -4.0,
            end = 20.0,
            beats = listOf(0.0, 0.5),
            from = from,
            to = to,
            passed = false,
            placed = false,
            unit = "beat",
            lines = lines,
            reason = reason,
            warnings = warnings,
            noLoop = noLoop,
            heardFrom = heardFrom,
            buildUp = buildUp,
            analysed = analysed,
        ),
)

class OverviewStateTest {
    private fun song(id: String) =
        MixOverview.Song(Track(null, null, null, 200, true, false, null, null, id, id, null, null, null, null), facts = null)

    private fun overview(
        picture: TransitionPicture?,
        to: String = "b",
        unsaved: MixesUnsaved? = null,
        heardSec: Double? = null,
    ) = MixOverview(
        from = song("a"),
        to = song(to),
        picture = picture,
        fault = null,
        heard = heardSec != null,
        steps = 0,
        last = false,
        edited = false,
        canUndo = false,
        progress = null,
        ofNext = false,
        queue = null,
        unsaved = unsaved,
        now = { heardSec },
    )

    @Test
    fun aLoopDoesNotTakeTheMarkerBack() {
        assertEquals(21.0, overview(aPicture(), heardSec = 21.0).at("b", 5.0))
    }

    @Test
    fun theSamePictureAgainLeavesADragAlone() {
        val before = OverviewState().after(overview(aPicture()), anew = false).copy(moving = Moving(true, 1.0, null))
        val same = before.after(overview(aPicture()), anew = false)
        assertSame(before.picture, same.picture)
        assertEquals(before.moving, same.moving)
        val moved = before.after(overview(aPicture(fromSec = 101.0)), anew = false)
        assertNotSame(before.picture, moved.picture)
        assertNull(moved.moving)
        assertNotSame(before.picture, before.after(overview(aPicture()), anew = true).picture)
    }

    @Test
    fun onlyTheRemarkChangesUnderTheFinger() {
        val state = OverviewState().after(overview(aPicture()), anew = false)
        val dragged = state.copy(moving = Moving(true, 0.5, null))
        assertEquals(state.remark(), dragged.copy(moving = null).remark())
        assertNotEquals(state.remark(), dragged.remark())
    }

    @Test
    fun aChangeThatIsNotSavedIsSaid() {
        for (picture in listOf(null, aPicture())) {
            val broken = OverviewState().after(overview(picture, unsaved = MixesUnsaved.UNREADABLE), anew = false)
            assertEquals(unsaved(MixesUnsaved.UNREADABLE), broken.remark())
            assertEquals(Said.Plain("x"), broken.copy(said = Said.Plain("x")).remark())
            assertNotEquals(broken.remark(), OverviewState().after(overview(picture), anew = false).remark())
        }
    }

    @Test
    fun whatWasSaidOfOtherSongsGoes() {
        val picture = aPicture(lines = listOf(drawnLine("gain", "volume")))
        val before =
            OverviewState().after(overview(picture), anew = false).copy(line = "gain", point = CurvePoint("gain", true, 1), said = Said.Plain("x"))
        val same = before.after(overview(picture), anew = false)
        assertEquals("gain", same.line)
        assertEquals(before.point, same.point)
        assertEquals(before.said, same.said)
        val other = before.after(overview(picture, to = "c"), anew = false)
        assertNull(other.line)
        assertNull(other.point)
        assertNull(other.said)
        val undrawn = before.after(overview(aPicture()), anew = false)
        assertNull(undrawn.line)
        assertNull(undrawn.point)
    }

    @Test
    fun theButtonIsThePlayersFromWhereTheMixIsHeard() {
        val state = OverviewState(picture = aPicture())
        assertFalse(state.isNear(null))
        assertFalse(state.isNear(-26.0))
        assertTrue(state.isNear(-24.0))
        assertTrue(OverviewState(picture = aPicture(heardFrom = 90.0)).isNear(-34.0))
        assertFalse(state.copy(preview = OverviewState.Preview.PLAYING).isNear(-1.0))
    }

    @Test
    fun theDrawingsToolsAreThereForADrawingOrUnderCustomize() {
        assertFalse(OverviewState(picture = aPicture(), customize = true).hasTools)
        assertTrue(OverviewState(picture = aPicture(lines = listOf(drawnLine("gain", "volume")))).hasTools)
        val kept = aPicture(lines = listOf(drawnLine("gain", "volume", byHand = false)))
        assertFalse(OverviewState(picture = kept).hasTools)
        assertTrue(OverviewState(picture = kept, customize = true).hasTools)
        assertFalse(OverviewState(picture = aPicture(kind = "loop"), line = "gain").hasTools)
    }

    @Test
    fun onlyWhatReplacesADrawingAsks() {
        val byHand = listOf(drawnLine("gain", "volume"), drawnLine("bassDb", "eq"), drawnLine("midDb", "eq"))
        val lines = byHand + drawnLine("noise", "effect", byHand = false)
        val picture = aPicture(lines = lines)
        assertEquals(2, drawingsReplaced(picture, TransitionChange.Preset("wave")))
        assertEquals(0, drawingsReplaced(picture, TransitionChange.Preset("custom")))
        assertEquals(1, drawingsReplaced(picture, TransitionChange.Shape("eq", "none")))
        assertEquals(0, drawingsReplaced(picture, TransitionChange.Shape("effect", "none")))
        assertEquals(0, drawingsReplaced(picture, TransitionChange.Bars(4)))
        assertEquals(2, drawingsReplaced(aPicture(lines = lines, buildUp = true), TransitionChange.Bars(4)))
        assertEquals(0, drawingsReplaced(picture, TransitionChange.Reset))
    }
}
