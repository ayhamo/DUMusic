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
import kotlin.test.assertSame

/** analysis-cases.md "Where the song ends" [all] (48129eb): only 1 s or more before the file's end, never more than 20 s cut. */
class ForkV2MusicEndTest {

    private fun song(duration: Double, contentEnd: Double) = ForkV2Analysis().also {
        it.durationSec = duration
        it.contentEndSec = contentEnd
    }

    @Test
    fun theMusicsEndIsPlannedAgainstOnlyWhenItEndsASecondOrMoreBeforeTheFile() {
        assertEquals(197.0, ForkV2Planner.musicEnd(song(200.0, 197.0)).durationSec, 1e-12)
        assertEquals(198.9, ForkV2Planner.musicEnd(song(200.0, 198.9)).durationSec, 1e-12)
        // exactly 1 s or under: the file's end, as the PC's musicEnd (`end >= durationSec - 1`) keeps it
        val oneSecond = song(200.0, 199.0)
        assertSame(oneSecond, ForkV2Planner.musicEnd(oneSecond))
        val close = song(200.0, 199.5)
        assertSame(close, ForkV2Planner.musicEnd(close))
        val none = song(200.0, Double.NaN)
        assertSame(none, ForkV2Planner.musicEnd(none))
    }

    @Test
    fun neverMoreThanTwentySecondsAreCut() {
        assertEquals(180.0, ForkV2Planner.musicEnd(song(200.0, 150.0)).durationSec, 1e-12)
        assertEquals(180.0, ForkV2Planner.musicEnd(song(200.0, 180.0)).durationSec, 1e-12)
    }
}
