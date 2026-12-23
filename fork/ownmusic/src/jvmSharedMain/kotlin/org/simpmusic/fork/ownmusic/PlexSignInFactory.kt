/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import org.simpmusic.fork.sources.plex.PlexSignIn
import java.util.UUID

/** Makes a sign-in to Plex over the app's own connection. Each one is a new device to Plex. */
class PlexSignInFactory internal constructor(private val http: OwnHttp) {
    fun create() = PlexSignIn(http.client, UUID.randomUUID().toString())
}
