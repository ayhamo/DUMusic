/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
