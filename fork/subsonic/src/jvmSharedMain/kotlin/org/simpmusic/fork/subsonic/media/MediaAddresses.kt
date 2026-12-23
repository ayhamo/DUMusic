/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.media

import io.ktor.http.Url
import io.ktor.http.formUrlEncode
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.auth.LoginParameters
import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.http.params

/**
 * Addresses of songs and covers.
 *
 * [stream] and [cover] carry no login, because a song's address goes everywhere: the media session,
 * databases, logs. They stay the same for as long as the song does. Whatever opens one adds the login
 * at the last moment with [withLogin] and files what it loads under [cacheKey].
 */
class MediaAddresses internal constructor(private val server: ServerAddress, private val transport: Transport) {
    fun stream(songId: String, quality: StreamQuality = StreamQuality.Original): String =
        transport.address("stream", params("id" to songId) + quality.params)

    /** [size] in pixels; null for the original picture. */
    fun cover(coverArt: String, size: Int? = null): String =
        transport.address("getCoverArt", params("id" to coverArt, "size" to size))

    /** [url] with a login when it is one of this server's without one, else as it is. Never log or store the result. */
    fun withLogin(url: String): String {
        val parsed = own(url) ?: return url
        return if (parsed.parameters.names().any { it in LoginParameters.NAMES }) url else transport.sign(url)
    }

    /**
     * The same key for the same bytes, with or without a login in [url] and whichever login it is. The
     * quality and size are part of it. Null when [url] isn't this server's.
     */
    fun cacheKey(url: String): String? {
        val parsed = own(url) ?: return null
        val content = parsed.parameters.entries()
            .filterNot { (name, _) -> name in LoginParameters.NAMES || name in COMMON }
            .flatMap { (name, values) -> values.map { name to it } }
            .sortedBy { it.first }
        return "subsonic:${parsed.host.lowercase()}:${parsed.port}${parsed.encodedPath}?${content.formUrlEncode()}"
    }

    /** Same scheme, host, port and path: another app behind the same host, or a plain-http copy, must not get the login. */
    private fun own(url: String): Url? {
        val parsed = runCatching { Url(url) }.getOrNull() ?: return null
        val base = Url(server.value)
        val sameServer = parsed.protocol == base.protocol &&
            parsed.host.equals(base.host, ignoreCase = true) &&
            parsed.port == base.port
        val inside = parsed.encodedPath.startsWith(base.encodedPath.trimEnd('/') + "/rest/") &&
            parsed.segments.none { it == "." || it == ".." }
        return parsed.takeIf { sameServer && inside }
    }

    private companion object {
        val COMMON = setOf("v", "c", "f")
    }
}
