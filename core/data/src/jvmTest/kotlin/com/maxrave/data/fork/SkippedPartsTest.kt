/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.common.SponsorBlockType
import kotlin.test.Test
import kotlin.test.assertEquals

class SkippedPartsTest {
    private fun skipped(stored: (SponsorBlockType) -> String?) = SponsorBlockType.toList().filter { it.isSkipped(stored(it)) }

    @Test
    fun aNewUserSkipsTheNonMusicPart() = assertEquals(listOf<SponsorBlockType>(SponsorBlockType.MUSIC_OFF_TOPIC), skipped { null })

    @Test
    fun aChoiceIsKept() {
        assertEquals(emptyList(), skipped { "FALSE" })
        assertEquals(listOf<SponsorBlockType>(SponsorBlockType.INTRO), skipped { if (it == SponsorBlockType.INTRO) "TRUE" else "FALSE" })
    }
}
