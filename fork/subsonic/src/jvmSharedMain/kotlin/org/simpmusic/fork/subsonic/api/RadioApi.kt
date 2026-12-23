/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.model.RadioStation

class RadioApi internal constructor(private val transport: Transport) {
    suspend fun stations(): List<RadioStation> =
        transport.call("getInternetRadioStations") { it.internetRadioStations?.internetRadioStation.orEmpty() }
}
