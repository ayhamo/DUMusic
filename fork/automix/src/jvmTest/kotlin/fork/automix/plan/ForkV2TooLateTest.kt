/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package fork.automix.plan

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A mix that could only begin after the playing song's end is not played, but can still be looked at. */
class ForkV2TooLateTest {
    @Test
    fun aMixPastTheSongsEndIsRefusedOnlyForPlaying() {
        assertTrue(ForkV2Automix.planBlend("a", "b", null, null, 200.0, 100.0, null).plan.durationSec > 0)
        assertFailsWith<IllegalStateException> { ForkV2Automix.planBlend("a", "b", null, null, 200.0, 197.0, null) }
        assertEquals(0.0, ForkV2Automix.planShown("a", "b", null, null, 200.0, 197.0).plan.durationSec)
    }

    @Test
    fun aSavedMixPlaysWithoutAnAnalysisAndNothingElseDoes() {
        val placed = ForkV2MixOverride.fromJson(ForkV2Json.parse("{\"v\":1,\"preset\":\"smooth\",\"bars\":8,\"gridBpm\":120,\"window\":{\"out\":{\"sec\":170.0},\"in\":{\"sec\":12.0}}}"))
        val p = assertNotNull(ForkV2Automix.planPlayed("a", "b", null, null, 200.0, 100.0, placed)).plan
        assertTrue(p.unanalysed)
        assertEquals(170.0, p.mixOutTrackTime, 1e-6)
        assertEquals(12.0, p.mixInTrackTime, 1e-6)
        assertNull(ForkV2Automix.planPlayed("a", "b", null, null, 200.0, 100.0, null))
        // a style alone has no place of its own
        val style = ForkV2MixOverride.fromJson(ForkV2Json.parse("{\"v\":1,\"preset\":\"smooth\"}"))
        assertNull(ForkV2Automix.planPlayed("a", "b", null, null, 200.0, 100.0, style))
    }
}
