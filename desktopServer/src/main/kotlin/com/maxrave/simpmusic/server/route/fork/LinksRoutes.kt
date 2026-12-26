/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.simpmusic.server.bridge.fork.musicLinkIn
import com.maxrave.simpmusic.server.bridge.fork.target
import com.maxrave.simpmusic.server.http.respondJson
import io.ktor.server.application.call
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import org.simpmusic.fork.spotifyapp.MusicLinks

/** Spotify and Apple Music links, opened from outside or pasted into the search. */
internal fun Route.linksRoutes(links: MusicLinks) {
    get("/fork/links/read") { call.respondJson(musicLinkIn(call.text("text"))) }
    get("/fork/links/open") { call.respondJson(links.target(call.text("address"))) }
}
