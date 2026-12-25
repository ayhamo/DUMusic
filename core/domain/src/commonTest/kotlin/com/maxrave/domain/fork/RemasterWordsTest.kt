/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.utils.trackMatchScore
import kotlin.test.Test
import kotlin.test.assertEquals

class RemasterWordsTest {
    private fun score(
        a: String,
        b: String,
    ) = trackMatchScore(a, listOf("X"), b, listOf("X"))

    @Test
    fun aRemasterIsTheSameSong() {
        assertEquals(1f, score("Hello - Remastered 2011", "Hello"))
        assertEquals(1f, score("Hello", "Hello (2011 Remaster)"))
        assertEquals(1f, score("Hello - Remastered", "Hello - 2009 Remaster"))
    }

    @Test
    fun theSongsOwnYearStays() {
        assertEquals(1f, score("1999 - Remastered 2019", "1999"))
        assertEquals(1f, score("1999 (Remastered)", "1999"))
        assertEquals(1f, score("1999 - 2019 Remaster", "1999"))
        assertEquals(0f, score("Summer 1969", "Winter 1969 Remastered"))
        assertEquals(listOf("summer", "1969"), listOf("summer", "1969").withoutRemaster())
    }

    @Test
    fun aRemixStaysAnotherRecording() {
        assertEquals(0f, score("Hello (Remix) - Remastered 2011", "Hello"))
    }
}
