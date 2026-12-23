/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.address

/** Loopback, the private ranges (10/8, 172.16/12, 192.168/16) and Tailscale's 100.64/10, as a literal IPv4. */
internal fun isPrivateIpv4(host: String): Boolean {
    val parts = ipv4Parts(host) ?: return false
    val (first, second) = parts
    return when (first) {
        10, 127 -> true
        172 -> second in 16..31
        192 -> second == 168
        else -> isTailscale(parts)
    }
}

internal fun isTailscaleIpv4(host: String): Boolean = ipv4Parts(host)?.let(::isTailscale) == true

private fun isTailscale(parts: List<Int>) = parts[0] == 100 && parts[1] in 64..127

private fun ipv4Parts(host: String): List<Int>? =
    host.split('.')
        .map { part -> part.takeIf { it.length in 1..3 && it.all(Char::isDigit) }?.toInt()?.takeIf { it <= 255 } ?: return null }
        .takeIf { it.size == 4 }
