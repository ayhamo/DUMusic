/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.home

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class HomeReloadTest {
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
