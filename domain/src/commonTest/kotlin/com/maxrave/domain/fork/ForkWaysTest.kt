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
package com.maxrave.domain.fork

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForkWaysTest {
    private var now = 0L
    private val ways = ForkWayMemory { now }

    @Test
    fun aFailedWayIsLeftOutForThatSongOnly() {
        assertEquals("link", ways.tryWay("a", "x") { "link" })
        ways.failed("a")
        assertNull(ways.tryWay("a", "x") { "link" })
        assertEquals("other", ways.tryWay("a", "y") { "other" })
        assertEquals("link", ways.tryWay("b", "x") { "link" })
    }

    @Test
    fun aSecondFailureLeavesOutTheSecondWayToo() {
        ways.served("a", "x")
        ways.failed("a")
        ways.served("a", "y")
        ways.failed("a")
        assertEquals(setOf("x", "y"), ways.benched("a"))
    }

    @Test
    fun aWayThatFoundNothingIsNotBlamed() {
        assertNull(ways.tryWay<String>("a", "x") { null })
        ways.failed("a")
        assertEquals(emptySet(), ways.benched("a"))
    }

    @Test
    fun comesBackAfterTenMinutesOrWhenForgotten() {
        ways.served("a", "x")
        ways.failed("a")
        now += 10 * 60_000
        assertEquals(emptySet(), ways.benched("a"))
        ways.served("a", "x")
        ways.failed("a")
        ways.forget("a")
        assertEquals(emptySet(), ways.benched("a"))
    }
}
