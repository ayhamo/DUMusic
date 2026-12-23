/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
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
