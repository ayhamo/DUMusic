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

import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** versions.md "No effect three times in a row": a move counts at its mix's real end, once; a called-off mix never. */
class ForkV2MovesTest {

    private fun plan(style: String) = ForkV2Planner.Plan().apply { this.style = style }

    @BeforeTest
    fun start() = ForkV2Moves.clear()

    @AfterTest
    fun end() = ForkV2Moves.clear()

    @Test
    fun aMixCalledOffNeverCounts() {
        val filter = plan("filter")
        repeat(3) { ForkV2Moves.ended(Any(), filter, reachedEnd = false) }
        assertEquals(emptyList(), ForkV2Moves.recentMoves())
        assertNull(ForkV2Moves.avoidedMove(), "three aborted filter mixes don't make a filter mix a trick")
    }

    @Test
    fun aMixThatRanOutCountsOnceHoweverOftenItIsSaid() {
        val filter = plan("filter")
        val mix = Any()
        ForkV2Moves.ended(mix, filter, reachedEnd = false) // a tick before the end
        ForkV2Moves.ended(mix, filter, reachedEnd = true)
        ForkV2Moves.ended(mix, filter, reachedEnd = true)
        assertEquals(listOf("filter"), ForkV2Moves.recentMoves())
        ForkV2Moves.ended(Any(), filter, reachedEnd = true)
        assertEquals("filter", ForkV2Moves.avoidedMove())
    }

    @Test
    fun anAbortedMixBetweenTwoHeardOnesDoesNotBreakOrMakeTheRun() {
        val filter = plan("filter")
        ForkV2Moves.ended(Any(), filter, reachedEnd = true)
        ForkV2Moves.ended(Any(), plan("blend").apply { shape = "echo" }, reachedEnd = false)
        ForkV2Moves.ended(Any(), filter, reachedEnd = true)
        assertEquals("filter", ForkV2Moves.avoidedMove())
    }
}
