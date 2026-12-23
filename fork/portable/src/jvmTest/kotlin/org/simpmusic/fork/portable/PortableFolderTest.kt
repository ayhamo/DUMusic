/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.portable

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PortableFolderTest {
    @Test
    fun `an installed app keeps its files beside SimpMusic's, not in them`() =
        assertEquals(File("person", ".simpmusic-fork"), PortableFolder.homeFor(null, "person", "person"))

    @Test
    fun `the portable app keeps them in its own folder`() {
        val portable = PortableFolder(File("usb"))
        assertEquals(portable.data, PortableFolder.homeFor(portable, "person", "person"))
    }

    @Test
    fun `a home given on purpose stays`() = assertNull(PortableFolder.homeFor(null, "elsewhere", "person"))
}
