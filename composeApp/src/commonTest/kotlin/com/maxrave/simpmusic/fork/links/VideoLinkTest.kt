/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.links

import com.eygraber.uri.Uri
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VideoLinkTest {
    @Test
    fun everyFormOfAVideoLinkGivesItsId() {
        listOf(
            "https://music.youtube.com/watch?v=dQw4w9WgXcQ&list=RD1",
            "https://youtu.be/dQw4w9WgXcQ?t=5",
            "https://www.youtube.com/embed/dQw4w9WgXcQ",
            "https://www.youtube.com/v/dQw4w9WgXcQ",
            "https://www.youtube.com/live/dQw4w9WgXcQ?si=x",
        ).forEach { assertEquals("dQw4w9WgXcQ", videoIdOf(Uri.parse(it)), it) }
    }

    @Test
    fun aLinkWithoutAVideoGivesNone() {
        listOf(
            "https://www.youtube.com/embed/videoseries?list=PL1",
            "https://www.youtube.com/embed/",
            "https://www.youtube.com/user/someone",
            "https://www.youtube.com/",
        ).forEach { assertNull(videoIdOf(Uri.parse(it)), it) }
    }
}
