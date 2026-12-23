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
package org.simpmusic.fork.sources.smb

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.assertProblem
import kotlin.test.Test
import kotlin.test.assertEquals

class SmbAddressTest {
    @Test
    fun `all the ways to write one`() {
        val music = SmbAddress("nas", 445, "Music", "")
        for (typed in listOf("smb://NAS/Music/", "\\\\NAS\\Music", "nas/Music", " cifs://user:pw@nas:445/Music")) {
            assertEquals(music, SmbAddress.parse(typed), typed)
        }
        assertEquals(SmbAddress("192.168.1.5", 1445, "My Music", "Rock/Live"), SmbAddress.parse("smb://192.168.1.5:1445/My Music/Rock/Live"))
        assertEquals(SmbAddress("::1", 1445, "m", ""), SmbAddress.parse("smb://[::1]:1445/m"))
    }

    @Test
    fun `its text gives it back`() {
        for (text in listOf("smb://nas/Music", "smb://nas:1445/Music/a b", "smb://[::1]/m")) assertEquals(text, SmbAddress.parse(text).toString())
    }

    @Test
    fun `what isn't one`() {
        for (typed in listOf("", "smb://", "smb://nas", "nas:99999/m", "a:b:c/m", "smb://nas/m/../n")) {
            assertProblem(Problem.Address) { SmbAddress.parse(typed) }
        }
    }
}
