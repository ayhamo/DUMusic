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
