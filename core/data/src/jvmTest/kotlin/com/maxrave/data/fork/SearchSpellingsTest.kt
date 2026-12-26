/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import kotlin.test.Test
import kotlin.test.assertEquals

class SearchSpellingsTest {
    @Test
    fun `letters SQLite cannot compare are asked for in every spelling`() {
        assertEquals(setOf("группа крови", "ГРУППА КРОВИ", "Группа крови", "Группа Крови"), searchSpellings("группа крови"))
        assertEquals(setOf("ÉL", "él", "Él"), searchSpellings("ÉL"))
        assertEquals(setOf("Hello you"), searchSpellings("Hello you"))
    }
}
