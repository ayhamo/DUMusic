/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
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
