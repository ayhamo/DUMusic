/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.fork.NextSongsRetry
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class NextSongsTest {
    @Test
    fun `each failure waits longer, up to a minute, and another part starts over`() =
        runTest {
            val retry = NextSongsRetry(this)
            val asked = mutableListOf<Long>()

            fun fail(token: String) {
                retry.onFailed(token) {
                    asked += currentTime / 1000
                    if (asked.size < 6) fail("a") else if (asked.size == 6) fail("b")
                }
            }
            fail("a")
            testScheduler.advanceUntilIdle()
            assertEquals(listOf<Long>(5, 15, 35, 75, 135, 195, 200), asked)
        }

    @Test
    fun `only the part that failed waits`() =
        runTest {
            val retry = NextSongsRetry(this)
            var waitedWhenAsked = true
            retry.onFailed("a") { waitedWhenAsked = retry.isWaiting("a") }
            assertTrue(retry.isWaiting("a"))
            assertFalse(retry.isWaiting("b"))
            testScheduler.advanceUntilIdle()
            assertFalse(waitedWhenAsked)
        }

    @Test
    fun `a token is asked for where it came from`() {
        assertTrue(continuesPage("PL1", "4qmFsgKVARIr", fromPlaylist = false))
        assertTrue(continuesPage("PL1", "other", fromPlaylist = true))
        assertFalse(continuesPage("RDAMVMa", "CDISOBILQ", fromPlaylist = false))
        assertFalse(continuesPage("RDAMVMa", "CDISOBILQ", fromPlaylist = true))
    }
}
