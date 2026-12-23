/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.navidrome

import org.simpmusic.fork.sources.Radio
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceStation
import org.simpmusic.fork.subsonic.api.RadioApi

/** The internet radio stations set up on the server. */
internal class NavidromeRadio(private val api: RadioApi, private val items: NavidromeItems) : Radio {
    override suspend fun stations(): List<SourceStation> = translated {
        api.stations().map { station ->
            // Navidrome gives a station's logo under this name even when its list doesn't mention one.
            val logo = station.coverArt ?: "ra-${station.id}"
            SourceStation(items.key(ItemKind.Radio, station.id), station.name, station.streamUrl, items.key(ItemKind.Cover, logo))
        }
    }
}
