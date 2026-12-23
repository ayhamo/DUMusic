/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals

class FreeFileTest {
    @Test
    fun `a file that is there is never handed out`() {
        val dir = createTempDirectory("free-file").toFile()
        try {
            val file = File(dir, "mixes.json")
            assertEquals(file, file.orNextFree())
            file.writeText("first")
            assertEquals(File(dir, "mixes (2).json"), file.orNextFree())
            File(dir, "mixes (2).json").writeText("second")
            assertEquals(File(dir, "mixes (3).json"), file.orNextFree())
        } finally {
            dir.deleteRecursively()
        }
    }
}
