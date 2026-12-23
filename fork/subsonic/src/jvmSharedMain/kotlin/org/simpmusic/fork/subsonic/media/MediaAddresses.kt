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
