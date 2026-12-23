/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.model.RadioStation
import kotlin.test.Test
import kotlin.test.assertEquals

class RadioApiTest : SubsonicServerTest() {
    @Test
    fun stations() {
        val stations = asked("getInternetRadioStations", answer = "radio_stations") { radio.stations() }
        assertEquals(
            listOf(
                RadioStation("r1", "1LIVE", "https://radio.example/1live.mp3", "https://radio.example", "ra-r1_0"),
                RadioStation("r2", "Plain", "http://radio.example/plain"),
            ),
            stations,
        )
    }
}
