/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.home

import kotlin.test.Test
import kotlin.test.assertEquals

class HomeOrderTest {
    @Test
    fun ownSourcesComeFirstUntilTheUserSaysOtherwise() {
        assertEquals(listOf("navidrome-1", "smb-2", "youtube", "spotify"), HomeOrder.of(null, listOf("navidrome-1", "smb-2")))
        assertEquals(listOf("youtube", "spotify"), HomeOrder.of("", emptyList()))
    }

    @Test
    fun savedOrderIsKept() {
        assertEquals(listOf("navidrome-1", "youtube", "smb-2", "spotify"), HomeOrder.of("navidrome-1,youtube,smb-2,spotify", listOf("smb-2", "navidrome-1")))
    }

    @Test
    fun newSourceGoesBeforeYouTubeAndRemovedOneIsLeftOut() {
        assertEquals(listOf("spotify", "new-3", "youtube", "smb-2"), HomeOrder.of("spotify,gone-9,youtube,smb-2", listOf("smb-2", "new-3")))
    }

    @Test
    fun hiddenPartKeepsItsPlace() {
        assertEquals(listOf("youtube", "spotify", "smb-2"), HomeOrder.with(listOf("smb-2", "spotify", "youtube"), listOf("youtube", "smb-2")))
    }

    @Test
    fun everyPartAppearsOnce() {
        assertEquals(listOf("youtube", "smb-2", "spotify"), HomeOrder.of("youtube,youtube,smb-2,smb-2", listOf("smb-2")))
    }
}
