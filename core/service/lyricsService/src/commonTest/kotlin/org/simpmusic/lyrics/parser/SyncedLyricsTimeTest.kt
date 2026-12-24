/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.parser

import kotlin.test.Test
import kotlin.test.assertEquals

class SyncedLyricsTimeTest {
    @Test
    fun twoDigitsAreHundredths() {
        val lines = parseSyncedLyrics("[00:27.90]one\n[01:02.05]two").lyrics?.lines.orEmpty()
        assertEquals(listOf("27900", "62050"), lines.map { it.startTimeMs })
    }
}
