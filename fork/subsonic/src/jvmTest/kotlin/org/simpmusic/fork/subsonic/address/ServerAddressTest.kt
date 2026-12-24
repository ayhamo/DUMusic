/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.address

import org.simpmusic.fork.subsonic.error.SubsonicException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerAddressTest {
    private fun normal(typed: String) = ServerAddress.parse(typed)?.value

    @Test
    fun `a typed scheme is kept`() {
        assertEquals("http://192.168.1.5:4533", normal("http://192.168.1.5:4533/"))
        assertEquals("https://192.168.1.5", normal("https://192.168.1.5"))
        assertEquals("http://music.example.com", normal(" http://music.example.com "))
        assertEquals("HTTP://music.example.com", normal("HTTP://music.example.com"))
    }

    @Test
    fun `a bare private or Tailscale address is http`() {
        assertEquals("http://192.168.1.5:4533", normal("192.168.1.5:4533"))
        assertEquals("http://10.0.0.2:4533/navidrome", normal("10.0.0.2:4533/navidrome/"))
        assertEquals("http://172.20.1.1", normal("172.20.1.1"))
        assertEquals("http://100.88.1.2:4533", normal("100.88.1.2:4533"))
        assertEquals("http://127.0.0.1:4533", normal("127.0.0.1:4533"))
    }

    @Test
    fun `a bare name or public address is https`() {
        assertEquals("https://music.example.com", normal("music.example.com/"))
        assertEquals("https://nas.tail1234.ts.net", normal("nas.tail1234.ts.net"))
        assertEquals("https://8.8.8.8:4533", normal("8.8.8.8:4533"))
        assertEquals("https://172.32.0.1", normal("172.32.0.1"))
        assertEquals("https://100.128.0.1", normal("100.128.0.1"))
        assertEquals("https://192.168.1.5.example.com", normal("192.168.1.5.example.com"))
    }

    @Test
    fun `what isn't an address is refused`() {
        assertNull(normal("  "))
        assertNull(normal("not a url"))
        assertNull(normal("192.168.1.5:99999"))
        assertNull(normal("192.168.1.5:0"))
        assertFailsWith<SubsonicException.InvalidAddress> { ServerAddress.of("not a url") }
    }

    @Test
    fun `private ranges stop at their edges`() {
        listOf("172.16.0.0", "172.31.255.255", "100.64.0.1", "100.127.255.254").forEach { assertTrue(isPrivateIpv4(it), it) }
        listOf(
            "172.15.0.1", "100.63.0.1", "192.169.0.1", "192.168.1", "192.168.1.256",
            "192.168.1.0005", "192.168.1.-1", "[::1]",
        ).forEach { assertFalse(isPrivateIpv4(it), it) }
    }

    @Test
    fun `an address copied from Navidrome's web page loses the page`() {
        assertEquals("http://192.168.1.5:4533", normal("http://192.168.1.5:4533/app/#/album/al1/show"))
        assertEquals("https://example.com/navidrome", normal("https://example.com/navidrome/app/#/login"))
        assertEquals("https://example.com/app", normal("https://example.com/app"))
    }

    @Test
    fun `a login inside the address is dropped`() {
        assertEquals("https://music.example.com", normal("https://me:hunter2@music.example.com"))
    }
}
