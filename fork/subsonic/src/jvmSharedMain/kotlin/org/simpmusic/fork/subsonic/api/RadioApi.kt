package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.model.RadioStation

class RadioApi internal constructor(private val transport: Transport) {
    suspend fun stations(): List<RadioStation> =
        transport.call("getInternetRadioStations") { it.internetRadioStations?.internetRadioStation.orEmpty() }
}
