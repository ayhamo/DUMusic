/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SavedLyricsTest {
    @Test
    fun onlyThePairsOwnLyricsChangeItsStamp() {
        SavedLyrics.saved("stamp-a")
        val first = SavedLyrics.stampOf("stamp-a", "stamp-b")
        SavedLyrics.saved("stamp-c")
        assertEquals(first, SavedLyrics.stampOf("stamp-a", "stamp-b"))
        SavedLyrics.saved("stamp-a")
        val second = SavedLyrics.stampOf("stamp-a", "stamp-b")
        assertTrue(second > first)
        SavedLyrics.saved("stamp-b")
        assertTrue(SavedLyrics.stampOf("stamp-a", "stamp-b") > second)
    }

    @Test
    fun aSongThatIsForgottenCountsAsChanged() {
        SavedLyrics.saved("old-a")
        val before = SavedLyrics.stampOf("old-a", "old-b")
        repeat(501) { SavedLyrics.saved("other-$it") }
        assertTrue(SavedLyrics.stampOf("old-a", "old-b") > before)
    }

    @Test
    fun everySavingIsToldOnce() {
        val before = SavedLyrics.changes.value
        repeat(2) { SavedLyrics.saved("told") }
        assertEquals(before + 2, SavedLyrics.changes.value)
    }
}
