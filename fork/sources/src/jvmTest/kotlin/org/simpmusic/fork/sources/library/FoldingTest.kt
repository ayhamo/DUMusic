/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.library

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals

class FoldingTest {
    /** Keys of albums and artists are made of it, so the short way must give what the long one gives. */
    @Test
    fun `plain text folds as any other`() {
        val signs = (Char(0)..Char(0x17F)).toList()
        val random = Random(7)
        val mixed = List(4_000) {
            // Half of them only plain signs with many spaces, or hardly any would go the short way.
            val from = if (it % 2 == 0) signs else "aZ9 -/.  ".toList()
            String(CharArray(random.nextInt(12)) { from.random(random) })
        }
        for (text in listOf("", " ", " AC/DC ", "a  b", "Beyoncé", "TITLE I") + signs.map { "$it" } + signs.map { "A $it b" } + mixed) {
            assertEquals(text.foldedFully(), text.folded(), text.map { it.code }.toString())
        }
    }
}
