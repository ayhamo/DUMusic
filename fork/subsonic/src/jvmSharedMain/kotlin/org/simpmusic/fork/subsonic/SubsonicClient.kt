/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic

import io.ktor.client.engine.HttpClientEngine
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.api.AlbumListApi
import org.simpmusic.fork.subsonic.api.AnnotationApi
import org.simpmusic.fork.subsonic.api.BrowsingApi
import org.simpmusic.fork.subsonic.api.DiscoveryApi
import org.simpmusic.fork.subsonic.api.LyricsApi
import org.simpmusic.fork.subsonic.api.PlaylistApi
import org.simpmusic.fork.subsonic.api.RadioApi
import org.simpmusic.fork.subsonic.api.ResumeApi
import org.simpmusic.fork.subsonic.api.SearchApi
import org.simpmusic.fork.subsonic.api.SystemApi
import org.simpmusic.fork.subsonic.auth.Credentials
import org.simpmusic.fork.subsonic.auth.LoginParameters
import org.simpmusic.fork.subsonic.http.Timeouts
import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.media.MediaAddresses
import org.simpmusic.fork.subsonic.plays.PlayReportTarget
import org.simpmusic.fork.subsonic.plays.ServerPlayReports
import java.io.Closeable

/**
 * One account on one Subsonic or OpenSubsonic server.
 *
 * Every call suspends, can be made from any thread, and reports what the server or the network did
 * wrong as a [org.simpmusic.fork.subsonic.error.SubsonicException].
 *
 * @param clientName what the server calls this app in its list of players
 * @param engine a shared Ktor engine, which stays open on [close]; by default the client has its own
 */
class SubsonicClient(
    val address: ServerAddress,
    credentials: Credentials,
    clientName: String = "SimpMusic",
    timeouts: Timeouts = Timeouts(),
    engine: HttpClientEngine? = null,
) : Closeable {
    private val transport = Transport(address, LoginParameters.of(credentials), clientName, timeouts, engine)

    val system = SystemApi(transport, credentials)
    val browsing = BrowsingApi(transport)
    val albumLists = AlbumListApi(transport)
    val search = SearchApi(transport)
    val playlists = PlaylistApi(transport)
    val annotations = AnnotationApi(transport)
    val discovery = DiscoveryApi(transport)
    val radio = RadioApi(transport)
    val lyrics = LyricsApi(transport)
    val resume = ResumeApi(transport)
    val media = MediaAddresses(address, transport)

    /** For a [org.simpmusic.fork.subsonic.plays.PlayReportQueue]. [username] is the one [SystemApi.checkLogin] gives. */
    fun playReports(username: String): PlayReportTarget =
        ServerPlayReports("$username@${address.value}", annotations, browsing)

    override fun close() = transport.close()
}
