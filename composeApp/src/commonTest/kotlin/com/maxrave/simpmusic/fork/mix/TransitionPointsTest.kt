/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.compose.ui.geometry.Offset
import com.maxrave.domain.fork.MoveHeld
import com.maxrave.domain.fork.TransitionOverview
import com.maxrave.domain.fork.TransitionPicture
import kotlin.math.abs
import kotlin.math.round
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TransitionPointsTest {
    private fun side() =
        TransitionOverview.Side(
            low = floatArrayOf(),
            mid = floatArrayOf(),
            high = floatArrayOf(),
            curves = emptyList(),
            rate = 1.0,
            bar = 81,
            firstBar = 0.0,
            barSec = 2.0,
            least = 80.0,
            most = 110.0,
            lateSec = 0.0,
        )

    private fun picture(
        points: List<Pair<Double, Double>> = listOf(2.0 to 0.0, 8.0 to 1.0),
        beats: List<Double> = emptyList(),
        beatMatch: String = "auto",
    ) = TransitionPicture(
        kind = "blend",
        bars = 8,
        fromBpm = 120.0,
        toBpm = 120.0,
        seconds = 16.0,
        fromSec = 100.0,
        toSec = 90.0,
        preset = "custom",
        length = 0,
        beatMatch = beatMatch,
        locked = false,
        shapes = emptyList(),
        overview =
            TransitionOverview(
                start = -4.0,
                end = 20.0,
                beats = beats,
                from = side(),
                to = side(),
                passed = false,
                placed = false,
                unit = "beat",
                lines = listOf(TransitionOverview.Line("gain", "volume", false, points, true)),
                reason = null,
                warnings = emptyList(),
                noLoop = null,
                heardFrom = 100.0,
                buildUp = false,
                analysed = true,
            ),
    )

    private fun line(vararg points: Pair<Double, Double>) = points.map { MixPoint(it.first, it.second) }

    /** The next song's volume in a drawing 240 wide, touched at seconds and heights. */
    private class Touch(picture: TransitionPicture) {
        val hand = CurveHand(picture, "gain")
        private val place = MixPlace(picture, 240f, 220f, 1f)

        private fun spot(sec: Double, height: Double) = Offset(place.x(sec), place.y("volume", false, height))

        fun press(sec: Double, height: Double) = hand.press(place, spot(sec, height), 14f, 14f)

        fun drag(sec: Double, height: Double) = hand.drag(place, spot(sec, height), 3f)

        fun release() = hand.release()?.also { done -> assertFalse(done.line?.outgoing == true) }

        fun drawn() = release()?.line?.points?.map { (sec, height) -> round(sec * 100) / 100 to round(height * 100) / 100 }
    }

    @Test
    fun aSongIsDraggedByWholeBeatsAndHeldAtItsLimits() {
        assertEquals(Pull(true, -0.5, -0.6, null), pulled(picture(), true, -0.6))
        assertTrue(abs(pulled(picture(beatMatch = "off"), true, -0.4).by + 0.4) < 1e-6)
        assertEquals(Pull(true, 10.0, 10.0, MoveHeld.ENDS_BEFORE_FIRST), pulled(picture(), true, 20.0))
        assertEquals(0.0, pulled(picture(), true, Double.NaN).by)
    }

    @Test
    fun aPointSnapsToQuartersOfABeatAndToTheTopAndBottom() {
        val picture = picture(beats = List(33) { it * 0.5 })
        assertEquals(MixPoint(1.0, 1.0), snapped(picture, MixPoint(1.05, 0.97)))
        assertEquals(MixPoint(1.125, 0.0), snapped(picture, MixPoint(1.07, 0.03)))
        assertEquals(MixPoint(16.0, 0.5), snapped(picture, MixPoint(99.0, 0.5)))
        assertEquals(MixPoint(1.06, 0.5), snapped(picture(), MixPoint(1.057, 0.5)))
    }

    @Test
    fun aThirdPointNeverSharesAPlace() {
        val step = line(0.0 to 1.0, 4.0 to 1.0, 4.0 to 0.0)
        assertNull(added(step, MixPoint(4.0, 0.5)))
        assertEquals(1, added(step, MixPoint(2.0, 0.5))?.second)
        val (points, index) = moved(step + MixPoint(8.0, 0.0), 3, MixPoint(4.0, 0.3))
        assertEquals(2, points.count { it.sec == 4.0 })
        assertEquals(MixPoint(4.0, 0.3), points[index])
    }

    @Test
    fun aPointPassesOthersWhichComeBack() {
        val line = line(0.0 to 1.0, 4.0 to 0.5, 8.0 to 0.2, 16.0 to 0.0)
        assertEquals(line(0.0 to 1.0, 10.0 to 0.4, 16.0 to 0.0) to 1, moved(line, 1, MixPoint(10.0, 0.4)))
        assertEquals(line, moved(line, 1, MixPoint(4.0, 0.5)).first)
        val step = line(0.0 to 1.0, 4.0 to 1.0, 4.0 to 0.0)
        assertEquals(step, moved(step, 2, MixPoint(2.0, 0.0)).first)
    }

    @Test
    fun thePenTakesThePlaceOfWhatIsUnderIt() {
        val pen = Pen()
        for (step in 0..40) pen.to(MixPoint(4 + step * 0.1, 0.5))
        assertEquals(line(0.0 to 1.0, 4.0 to 0.5, 8.0 to 0.5, 16.0 to 0.0), pen.over(line(0.0 to 1.0, 5.0 to 1.0, 16.0 to 0.0)))
    }

    @Test
    fun aPointIsDraggedAndStopsAtTheMixsEnd() {
        val touch = Touch(picture())
        assertTrue(touch.press(8.0, 1.0))
        touch.drag(19.5, 0.5)
        assertEquals(1, touch.hand.lit(false))
        assertEquals(listOf(2.0 to 0.0, 16.0 to 0.5), touch.drawn())
    }

    @Test
    fun aTapSelectsOrAddsAndADragDraws() {
        val touch = Touch(picture())
        touch.press(8.0, 1.0)
        val tapped = touch.release()
        assertEquals(CurvePoint("gain", false, 1), tapped?.select)
        assertNull(tapped?.line)
        touch.press(12.0, 0.3)
        val added = touch.release()
        assertEquals(CurvePoint("gain", false, 2), added?.select)
        assertEquals(3, added?.line?.points?.size)

        val other = Touch(picture())
        other.press(7.0, 0.2)
        for (step in 1..30) other.drag(7 + step * 0.1, 0.2)
        assertEquals(listOf(2.0 to 0.0, 7.0 to 0.2, 10.0 to 0.2), other.drawn())
        assertFalse(other.press(-3.0, 0.5))
    }

    @Test
    fun aLineWithTooManyPointsGoesBack() {
        val touch = Touch(picture(List(MOST_POINTS) { it * 0.05 to 0.0 }))
        touch.press(12.0, 0.8)
        val done = touch.release()
        assertEquals(MOST_POINTS + 1, done?.line?.points?.size)
        assertNull(done?.select)
        assertEquals(MOST_POINTS, touch.hand.points(false).size)
    }
}
