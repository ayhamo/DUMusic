/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
