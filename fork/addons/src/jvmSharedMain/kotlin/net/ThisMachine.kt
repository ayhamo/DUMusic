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
package org.simpmusic.fork.addons.net

import java.net.Inet4Address
import java.net.InetAddress

/**
 * Whether a host is this machine. Addresses are parsed, never looked up, and
 * in every spelling a system accepts: `127.1`, `2130706433`, `0x7f.1` and `[::ffff:127.0.0.1]` are all
 * this machine.
 */
internal object ThisMachine {
    fun holds(host: String): Boolean {
        val h = clean(host)
        return h == "localhost" || h.endsWith(".localhost") || address(h)?.let { holds(it) } == true
    }

    fun holds(address: InetAddress): Boolean {
        val v4 = v4Of(address) ?: return address.isLoopbackAddress || address.isAnyLocalAddress
        return v4[0].toInt() == 127 || v4[0].toInt() == 0
    }

    private fun clean(host: String) = host.trim().lowercase().removePrefix("[").removeSuffix("]").trimEnd('.')

    private fun address(h: String): InetAddress? {
        if (':' !in h) return ipv4(h)?.let { InetAddress.getByAddress(it) }
        val literal = h.substringBefore('%')
        // Only a literal's characters, so this can't turn into a DNS lookup.
        if (literal.any { it !in "0123456789abcdef:." }) return null
        return runCatching { InetAddress.getByName(literal) }.getOrNull()
    }

    /** An IPv4 address, also one written inside an IPv6 one (`::a.b.c.d`). */
    private fun v4Of(address: InetAddress): ByteArray? {
        val b = address.address
        if (address is Inet4Address) return b
        val embedded = (0 until 12).all { b[it].toInt() == 0 } && (12 until 15).any { b[it].toInt() != 0 }
        return if (embedded) b.copyOfRange(12, 16) else null
    }

    /** One to four parts, each decimal, octal (0…) or hex (0x…), the last filling what is left. */
    private fun ipv4(text: String): ByteArray? {
        val parts = text.split('.').map { part(it) ?: return null }
        if (parts.size > 4 || parts.dropLast(1).any { it > 255 }) return null
        val lastBits = 8 * (5 - parts.size)
        if (parts.last() >= (1L shl lastBits)) return null
        var value = parts.last()
        parts.dropLast(1).forEachIndexed { i, p -> value = value or (p shl (8 * (3 - i))) }
        return ByteArray(4) { (value shr (8 * (3 - it))).toByte() }
    }

    private fun part(p: String): Long? = when {
        p.isEmpty() || p.length > 12 -> null
        p.startsWith("0x") -> p.drop(2).takeIf { d -> d.isNotEmpty() && d.all { it in "0123456789abcdef" } }?.toLongOrNull(16)
        p.any { it !in '0'..'9' } -> null
        p.length > 1 && p[0] == '0' -> p.toLongOrNull(8)
        else -> p.toLongOrNull()
    }
}
