/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Where a song ends for a mix, and a song that is followed by itself. */
class ForkV2SongEndTest {
    @AfterTest
    fun forget() {
        ForkV2Automix.musicEnd = null
        ForkV2Automix.mixedLater = null
    }

    private fun placed(sec: Double) =
        ForkV2MixOverride.fromJson(ForkV2Json.parse("{\"v\":1,\"preset\":\"smooth\",\"bars\":8,\"gridBpm\":120,\"window\":{\"out\":{\"sec\":$sec},\"in\":{\"sec\":12.0}}}"))

    @Test
    fun aSongIsNeverMixedIntoItself() {
        assertFailsWith<IllegalStateException> { ForkV2Automix.planPlayed("a", "a", null, null, 200.0, 100.0, placed(170.0)) }
        assertFailsWith<IllegalStateException> { ForkV2Automix.planBlend("a", "a", null, null, 200.0, 100.0, null) }
    }

    @Test
    fun aMixComesBeforeAnEndThatIsNoMusic() {
        fun mix(from: String = "a", pos: Double = 60.0) = ForkV2Automix.planBlend(from, "c", null, null, 200.0, pos, null).plan
        val whole = mix()
        ForkV2Automix.musicEnd = { if (it == "a") 160.0 else null }
        val cut = mix()
        assertTrue(cut.mixOutTrackTime + cut.durationSec <= 160.0 + 1e-6, "${cut.mixOutTrackTime} + ${cut.durationSec}")
        assertEquals(whole.mixOutTrackTime, mix(from = "b").mixOutTrackTime, "another song")
        assertFailsWith<IllegalStateException> { mix(pos = 170.0) }
    }

    @Test
    fun aMixPlacedLaterKeepsItsPlace() {
        var later: String? = null
        ForkV2Automix.mixedLater = { later = it }
        ForkV2Automix.musicEnd = { 160.0 }
        assertEquals(170.0, ForkV2Automix.planPlayed("a", "b", null, null, 200.0, 60.0, placed(170.0))!!.plan.mixOutTrackTime, 1e-6)
        assertEquals("a", later)
        ForkV2Automix.planPlayed("a", "b", null, null, 200.0, 60.0, placed(100.0))
        assertEquals(null, later)
        ForkV2Automix.tellLater("a", placed(170.0))
        assertEquals("a", later)
        ForkV2Automix.noMix()
        assertEquals(null, later)
        assertEquals(160.0, ForkV2Automix.endOf("a", 200.0, placed(100.0)))
        ForkV2Automix.musicEnd = { 20.0 }
        assertEquals(200.0, ForkV2Automix.endOf("a", 200.0, null), "too short to be the song")
    }
}
