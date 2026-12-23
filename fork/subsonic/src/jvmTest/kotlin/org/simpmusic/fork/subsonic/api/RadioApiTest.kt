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
