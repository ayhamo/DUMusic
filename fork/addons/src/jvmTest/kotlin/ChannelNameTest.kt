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
package org.simpmusic.fork.addons

import org.simpmusic.fork.addons.match.ChannelName
import org.simpmusic.fork.addons.match.SameSong
import kotlin.test.Test
import kotlin.test.assertEquals

class ChannelNameTest {
    private fun artist(channel: String, title: String = "Song") = ChannelName.tidy(Song("x", title, channel)).artist

    @Test
    fun channelsBecomeArtists() {
        assertEquals("The Weeknd", artist("The Weeknd - Topic"))
        assertEquals("The Weeknd", artist("TheWeekndVEVO"))
        assertEquals("Lady Gaga, Bruno Mars", artist("LadyGagaVEVO, Bruno Mars"))
        assertEquals("AC/DC", artist("acdcVEVO", "AC/DC - Thunderstruck (Official Video)"))
        assertEquals("Vevo", artist("Vevo"))
        assertEquals("The Weeknd", artist("The Weeknd"))
    }

    @Test
    fun anOfficialUploadIsTheAlbumSong() {
        val song = Song("x", "The Weeknd - Blinding Lights (Official Audio)", "TheWeekndVEVO", durationSec = 203.0)
        fun row(id: String, title: String, artist: String) = SameSong.Row(id, title, artist, null, 200.0, null)
        assertEquals("right", SameSong.of(song, listOf(row("cover", "Blinding Lights", "Teddy Swims"), row("remix", "Blinding Lights (Remix)", "The Weeknd"), row("right", "Blinding Lights", "The Weeknd")))?.id)
    }
}
