package org.simpmusic.fork.ownmusic

import org.simpmusic.fork.sources.plex.PlexSignIn
import java.util.UUID

/** Makes a sign-in to Plex over the app's own connection. Each one is a new device to Plex. */
class PlexSignInFactory internal constructor(private val http: OwnHttp) {
    fun create() = PlexSignIn(http.client, UUID.randomUUID().toString())
}
