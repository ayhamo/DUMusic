/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.address

import org.simpmusic.fork.subsonic.error.SubsonicException
import java.net.URI

/** A server's address in the one form the rest of the module uses: with a scheme, without a trailing slash or a login. */
@ConsistentCopyVisibility
data class ServerAddress private constructor(val value: String) {
    val isHttps: Boolean get() = value.startsWith("https://", ignoreCase = true)

    val host: String get() = URI(value).host

    override fun toString(): String = value

    companion object {
        /** The address someone typed, or [SubsonicException.InvalidAddress]. */
        fun of(typed: String): ServerAddress = parse(typed) ?: throw SubsonicException.InvalidAddress()

        /**
         * The address someone typed, or null when it isn't one.
         *
         * Without a scheme, a private or Tailscale IPv4 gets `http://` (Navidrome serves plain http and
         * such an address has no certificate) and everything else `https://`. A typed scheme is kept.
         */
        fun parse(typed: String): ServerAddress? {
            val trimmed = typed.trim().withoutWebPage().trimEnd('/')
            if (trimmed.isEmpty()) return null
            val url = if (trimmed.hasHttpScheme()) trimmed else schemeFor(trimmed) + trimmed
            val uri = runCatching { URI(url) }.getOrNull() ?: return null
            if (uri.host.isNullOrBlank() || uri.port == 0 || uri.port > MAX_PORT) return null
            return ServerAddress(url.withoutUserInfo(uri))
        }

        private fun schemeFor(address: String): String {
            val host = address.substringBefore('/').substringBefore(':')
            return if (isPrivateIpv4(host)) "http://" else "https://"
        }

        private fun String.hasHttpScheme() =
            startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)

        /** `http://host/app/#/album/1`, copied from Navidrome's web page, is the server at `http://host`. */
        private fun String.withoutWebPage(): String {
            val page = substringBefore('#')
            return (if (page.length < length) page.trimEnd('/').removeSuffix("/app") else page).substringBefore('?')
        }

        /** `http://name:password@host` would put a password into every address built from it. */
        private fun String.withoutUserInfo(uri: URI): String =
            uri.rawUserInfo?.let { replaceFirst("$it@", "") } ?: this

        private const val MAX_PORT = 65_535
    }
}
