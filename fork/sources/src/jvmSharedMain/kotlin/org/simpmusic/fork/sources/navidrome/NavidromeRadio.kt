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
