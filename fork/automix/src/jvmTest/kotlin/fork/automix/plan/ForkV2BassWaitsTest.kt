/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.math.roundToInt
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** The bass of a blend changes hands where the next song has some. */
class ForkV2BassWaitsTest {
    @BeforeTest
    fun noHistory() = ForkV2Moves.clear()

    @AfterTest
    fun forget() = ForkV2Moves.clear()

    /** A song with bass where [bass] says so. */
    private fun song(bass: (Double) -> Boolean) = ForkV2PlannerTest.song("a", 120.0, 200.0, 0.9).also { a ->
        a.bassCurve = ForkV2Analysis.Curve().also { c ->
            c.step = 0.1
            c.values = DoubleArray(2000) { if (bass(it * 0.1)) 1.0 else 0.0 }
        }
    }

    private val middle = ForkV2Planner.Swap().also { it.at = 0.5 }

    /** 8 bars of 2 s: the playing song from its second 150, the next one from its start. */
    private fun waits(next: ForkV2Analysis, spans: Array<DoubleArray>? = arrayOf(), playing: ForkV2Analysis = song { true }) =
        ForkV2Planner.bassWaits(middle, playing, next, 150.0, 16.0, 0.0, 1.0, 8, spans)

    @Test
    fun itWaitsForTheNextSongsBass() {
        val s = waits(song { it >= 12 })
        assertEquals(0.75, s.at)
        assertEquals(ForkV2Planner.FOR_THE_BASS, s.moved)
        assertEquals(0.625, waits(song { it >= 10 }).at)
        assertEquals(0.75, waits(song { it >= 14 }).at, "at the latest at three quarters")
    }

    @Test
    fun itStaysWhereNothingIsWon() {
        assertSame(middle, waits(song { true }))
        assertSame(middle, waits(song { it >= 8.7 }), "under a second")
        assertSame(middle, waits(song { it >= 12 }, playing = song { it < 158 }), "the playing song has none either")
        assertSame(middle, waits(song { it >= 12 }.also { it.bassCurve = null }))
    }

    @Test
    fun itNeverMovesOntoASungLine() {
        // sung over the bars at 10 and 12 s
        assertSame(middle, waits(song { it >= 12 }, arrayOf(doubleArrayOf(159.0, 164.0))))
        assertEquals(0.625, waits(song { it >= 12 }, arrayOf(doubleArrayOf(161.0, 164.0))).at)
    }

    @Test
    fun itGoesEarlierWhenThePlayingSongLosesItsBass() = assertEquals(0.25, waits(song { true }, playing = song { it < 154 }).at)

    /** The faders, the filters and the bass of a style turn there, and the playing song holds until then. */
    @Test
    fun theStyleTurnsWithTheBass() {
        for ((id, key) in listOf("melt" to "highpassHz", "blend" to "bassDb")) {
            val lanes = ForkV2MixOverride.lanesOf(id)!!
            val usual = ForkV2MixOverride.namedCurves(lanes, 16.0, 0.5)!!
            val later = ForkV2MixOverride.namedCurves(lanes, 16.0, 0.5, 0.75)!!
            assertEquals(4.0, later.out[key]!![0][0] - usual.out[key]!![0][0], 1e-6, id)
        }
        val melt = ForkV2MixOverride.namedCurves(ForkV2MixOverride.lanesOf("melt")!!, 16.0, 0.5, 0.75)!!
        assertEquals(12.0, melt.out["gain"]!!.last { it[1] == 1.0 }[0], 1e-6)
        fun held(moved: String?) = ForkV2Mix.djShape(ForkV2Planner.Plan().apply { style = "blend"; bpm = 120.0; swapAt = 0.75; swapMoved = moved }, 16.0, 161)[1][112]
        assertTrue(held(ForkV2Planner.FOR_THE_BASS) > held(null) + 0.05f, "the playing song's own fader")
    }

    @Test
    fun thePlannerWaitsToo() {
        val from = song { true }
        val plain = ForkV2PlannerTest.plan(ForkV2Planner.Settings().apply { version = 3 }, from, song { true }, 60.0)
        assertEquals("blend", plain.style, plain.reason)
        assertNull(plain.swapMoved)
        val at = plain.mixInTrackTime + 0.74 * plain.durationSec
        val p = ForkV2PlannerTest.plan(ForkV2Planner.Settings().apply { version = 3 }, from, song { it >= (at * 10).roundToInt() / 10.0 }, 60.0)
        assertEquals("blend", p.style, p.reason)
        assertNull(p.shape)
        assertEquals(ForkV2Planner.FOR_THE_BASS, p.swapMoved, p.reason)
    }

    /** It is silent where its bass would be read. */
    @Test
    fun notForANextSongSetToComeInLate() {
        fun placed(late: Double, next: ForkV2Analysis) = ForkV2Planner.plan(
            ForkV2Planner.Settings().apply { version = 3 }, "a", "b", song { true }, next, 200.0, 60.0, 64.5, null,
            ForkV2MixOverride().apply { `in` = ForkV2MixOverride.Position(null, 0, 0, 0.5, late) },
        )
        val plain = placed(0.0, song { true })
        val next = song { it >= plain.mixInTrackTime + 0.74 * plain.durationSec }
        assertEquals(ForkV2Planner.FOR_THE_BASS, placed(0.0, next).swapMoved)
        assertNull(placed(1.0, next).swapMoved)
    }
}
