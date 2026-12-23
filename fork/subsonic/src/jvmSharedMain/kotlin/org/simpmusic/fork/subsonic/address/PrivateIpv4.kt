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
