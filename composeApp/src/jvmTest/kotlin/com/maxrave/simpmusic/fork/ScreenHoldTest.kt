/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenHoldTest {
    private val calls = mutableListOf<Boolean>()
    private val hold = ScreenHold { calls += it }

    @Test
    fun onlyASeenWindowHoldsTheScreen() {
        hold.add()
        assertEquals(emptyList(), calls)
        hold.windowSeen = true
        hold.windowSeen = false
        assertEquals(listOf(true, false), calls)
    }

    @Test
    fun theLastPageLetsGo() {
        hold.windowSeen = true
        hold.add()
        hold.add()
        hold.remove()
        assertEquals(listOf(true), calls)
        hold.remove()
        assertEquals(listOf(true, false), calls)
    }

    @Test
    fun aPagePausedWhileHiddenDoesNotComeBack() {
        hold.windowSeen = true
        hold.add()
        hold.windowSeen = false
        hold.remove()
        hold.windowSeen = true
        assertEquals(listOf(true, false), calls)
    }
}
