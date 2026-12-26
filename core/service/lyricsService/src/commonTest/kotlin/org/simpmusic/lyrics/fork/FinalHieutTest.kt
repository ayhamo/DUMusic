/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import org.simpmusic.lyrics.romanization.HangulRomanizer
import kotlin.test.Test
import kotlin.test.assertEquals

class FinalHieutTest {
    @Test
    fun aFinalHieutJoinsTheNextConsonantOrIsSilent() {
        assertEquals("joseumnida", HangulRomanizer.romanize("좋습니다"))
        assertEquals("jota", HangulRomanizer.romanize("좋다"))
        assertEquals("joa", HangulRomanizer.romanize("좋아"))
        assertEquals("joko", HangulRomanizer.romanize("좋고"))
        assertEquals("manta", HangulRomanizer.romanize("많다"))
        assertEquals("mana", HangulRomanizer.romanize("많아"))
    }

    @Test
    fun otherSyllablesStayAsTheyWere() {
        assertEquals("jonneun", HangulRomanizer.romanize("좋는"))
        assertEquals("hangugeo", HangulRomanizer.romanize("한국어"))
        assertEquals("jot da", HangulRomanizer.romanize("좋 다"))
    }
}
