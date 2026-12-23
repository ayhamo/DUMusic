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
package com.maxrave.simpmusic.fork

import com.maxrave.simpmusic.WindowsProtocolRegistrar
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkOwnerTest {
    private fun registered(exe: String) = "    (Default)    REG_SZ    \"$exe\" \"%1\""

    @Test
    fun `an unregistered scheme and one whose app is gone are free`() {
        assertTrue(WindowsProtocolRegistrar.isFree(null) { true })
        assertTrue(WindowsProtocolRegistrar.isFree(registered("""D:\old place\SimpMusic Fork.exe""")) { false })
        assertTrue(WindowsProtocolRegistrar.isFree(registered("""C:\jdk\bin\javaw.exe""")) { true })
    }

    @Test
    fun `an installed SimpMusic keeps its links`() {
        val exe = """C:\Users\Some One\AppData\Local\SimpMusic\SimpMusic.exe"""
        assertFalse(WindowsProtocolRegistrar.isFree(registered(exe)) { it == exe })
        // not ours to judge: an entry without quotes, and a path that came out unreadable
        assertFalse(WindowsProtocolRegistrar.isFree("    (Default)    REG_SZ    C:\\app.exe %1") { false })
        assertFalse(WindowsProtocolRegistrar.isFree(registered("C:\\M\uFFFDsik\\SimpMusic.exe")) { false })
    }

    @Test
    fun `only login pages take a scheme`() {
        assertEquals("wordbyword", loginScheme("https://www.last.fm/api/auth/?api_key=x"))
        assertEquals("simpmusic", loginScheme("https://discord.com/oauth2/authorize?client_id=1"))
        assertEquals("simpmusic", loginScheme("https://libre.fm/api/auth/?api_key=x&cb=simpmusic%3A%2F%2Flibrefm-auth"))
        assertNull(loginScheme("https://libre.fm/"))
        assertNull(loginScheme("https://www.last.fm/music/Adele"))
    }
}
