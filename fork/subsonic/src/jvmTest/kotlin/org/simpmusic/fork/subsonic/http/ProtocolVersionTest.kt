/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.http

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProtocolVersionTest {
    @Test
    fun parses() {
        assertEquals(ProtocolVersion(1, 16, 1), ProtocolVersion.parse("1.16.1"))
        assertEquals(ProtocolVersion(1, 15, 0), ProtocolVersion.parse("1.15"))
        listOf(null, "", "1", "one.two", "1.2.3.4").forEach { assertNull(ProtocolVersion.parse(it)) }
        assertTrue(ProtocolVersion(1, 9, 0) < ProtocolVersion(1, 13, 0))
    }

    @Test
    fun `follows the server, but not past what this app knows`() {
        val version = NegotiatedVersion()
        version.learn(ProtocolVersion(1, 15, 0))
        assertEquals("1.15.0", version.current.toString())
        version.learn(ProtocolVersion(2, 0, 0))
        assertEquals("1.16.1", version.current.toString())
    }
}
