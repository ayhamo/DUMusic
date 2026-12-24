/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.common.MERGING_DATA_TYPE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IsrcMemoryTest {
    private val memory = IsrcMemory(maxSongs = 2)

    @Test
    fun aCodeIsKeptWithoutItsSeparators() {
        memory.learn("${MERGING_DATA_TYPE.VIDEO}one", "us-ug1-19-04206")
        assertEquals("USUG11904206", memory.of("one"))
    }

    @Test
    fun whatIsNoCodeIsNotKept() {
        listOf(null, "", "8412", "USUG1190420", "USUG119042067").forEach { memory.learn("one", it) }
        memory.learn(null, "USUG11904206")
        assertNull(memory.of("one"))
    }

    @Test
    fun manyAreLearnedAtOnce() {
        memory.learn("one", "USUG11904201")
        memory.learn(listOf("two" to "USUG11904202", null to "USUG11904203", "one" to "8412", "three" to "USUG11904204"))
        assertEquals(listOf(null, "USUG11904202", "USUG11904204"), listOf("one", "two", "three").map(memory::of))
    }

    @Test
    fun theSongLearnedLongestAgoGoesFirst() {
        memory.learn("one", "USUG11904201")
        memory.learn("two", "USUG11904202")
        memory.learn("one", "USUG11904203")
        memory.learn("three", "USUG11904204")
        assertEquals(listOf("USUG11904203", null, "USUG11904204"), listOf("one", "two", "three").map(memory::of))
    }
}
