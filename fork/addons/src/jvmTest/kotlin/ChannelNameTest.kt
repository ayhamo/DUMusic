/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
