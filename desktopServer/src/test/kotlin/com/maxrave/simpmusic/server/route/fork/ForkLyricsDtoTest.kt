/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.domain.data.model.lyrics.LyricsOffset
import com.maxrave.domain.data.model.lyrics.LyricsOffsetTarget
import com.maxrave.domain.data.player.AudioOutputKind
import com.maxrave.domain.data.player.OutputRef
import com.maxrave.simpmusic.server.http.HttpFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ForkLyricsDtoTest {
    @Test
    fun anOffsetComesBackForWhatItWasFor() {
        val output = OutputRef("wasapi/{1}", "Headphones", AudioOutputKind.BLUETOOTH)
        for (target in listOf(LyricsOffsetTarget.AllSongs, LyricsOffsetTarget.Song("id"), LyricsOffsetTarget.Output(output))) {
            assertEquals(target, LyricsOffset(target, 300).toDto().target())
        }
    }

    @Test
    fun anUnknownTargetIsRefused() {
        assertThrows(HttpFailure::class.java) { LyricsOffsetDto("album", "id", "", "", 0).target() }
        assertThrows(HttpFailure::class.java) { LyricsOffsetDto("output", "id", "", "ROCKET", 0).target() }
    }
}
