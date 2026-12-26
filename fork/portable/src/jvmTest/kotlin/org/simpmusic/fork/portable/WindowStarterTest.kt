/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.portable

import kotlin.test.Test
import kotlin.test.assertEquals

class WindowStarterTest {
    @Test
    fun `the window learns who started it and its exit code is passed on`() {
        val windows = System.getProperty("os.name").startsWith("Windows")
        val command = if (windows) listOf("cmd", "/c", "exit %DUMUSIC_STARTER%7") else listOf("printenv", "DUMUSIC_STARTER")
        assertEquals(if (windows) 17 else 0, runWindow(command))
    }
}
