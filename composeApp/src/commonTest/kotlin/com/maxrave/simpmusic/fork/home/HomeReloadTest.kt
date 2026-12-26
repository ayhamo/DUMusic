/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.home

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration

class HomeReloadTest {
    @Test
    fun aGoodLoadRunsOnce() =
        runBlocking {
            val tries = mutableListOf<Boolean>()
            loadWithRetries(pause = { error("no pause expected") }) { isRetry -> tries.add(isRetry) }
            assertEquals(listOf(false), tries)
        }

    @Test
    fun retriesStopAtTheFirstSuccess() =
        runBlocking {
            val tries = mutableListOf<Boolean>()
            val waited = mutableListOf<Duration>()
            loadWithRetries(pause = { waited += it }) { isRetry ->
                tries += isRetry
                tries.size == 3
            }
            assertEquals(listOf(false, true, true), tries)
            assertEquals(HOME_RETRY_PAUSES.take(2), waited)
        }

    @Test
    fun givesUpAfterTheLastPauseAndEachPauseIsLonger() =
        runBlocking {
            var tries = 0
            val waited = mutableListOf<Duration>()
            loadWithRetries(pause = { waited += it }) {
                tries++
                false
            }
            assertEquals(HOME_RETRY_PAUSES.size + 1, tries)
            assertEquals(HOME_RETRY_PAUSES, waited)
            assertTrue(waited.zipWithNext().all { (a, b) -> a < b })
        }

    @Test
    fun aNewerLoadEndsTheRetries() =
        runBlocking {
            var tries = 0
            var waiting = false
            val old =
                launch {
                    loadWithRetries(
                        pause = {
                            waiting = true
                            awaitCancellation()
                        },
                    ) {
                        tries++
                        false
                    }
                }
            while (!waiting) yield()
            old.cancel()
            old.join()
            assertEquals(1, tries)
        }

    @Test
    fun anotherChipOrAccountIsAnotherHome() {
        val account = HomeAccount(cookie = "a", pageId = "", authUser = 0)
        val home = HomeFeed(account, chip = null)
        assertEquals(home, HomeFeed(account.copy(), chip = null))
        assertNotEquals(home, HomeFeed(account, chip = "sleep"))
        assertNotEquals(home, HomeFeed(account.copy(cookie = "b"), chip = null))
        assertNotEquals(home, HomeFeed(account.copy(pageId = "brand"), chip = null))
        assertNotEquals(home, HomeFeed(account.copy(authUser = 1), chip = null))
    }

    @Test
    fun theCookieIsNotPrinted() {
        val feed = HomeFeed(HomeAccount(cookie = "secret", pageId = "page", authUser = 0), chip = null)
        assertFalse("secret" in feed.toString())
    }
}
