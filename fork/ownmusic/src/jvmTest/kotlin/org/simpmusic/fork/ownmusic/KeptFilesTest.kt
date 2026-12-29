/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import org.simpmusic.fork.ownmusic.kept.KeptFiles
import org.simpmusic.fork.sources.model.ItemKind
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class KeptFilesTest {
    private val folder = Files.createTempDirectory("files").toFile()
    private val one = key(ItemKind.Song, "1")

    @AfterTest
    fun clean() {
        folder.deleteRecursively()
    }

    /** Files on users' disks are called this, so another way to write it would lose them. */
    @Test
    fun namesStayAsTheyAre() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223", KeptFiles.hash("abc"))
        assertEquals("e3b0c44298fc1c149afbf4c8996fb924", KeptFiles.hash(""))
    }

    @Test
    fun theLaterOfTwoVersionsCounts() {
        val files = KeptFiles(folder)
        val old = files.place(one, "old", "mp3").apply { writeText("old") }
        val new = files.place(one, "new", "mp3").apply { writeText("new") }
        val time = 1_700_000_000_000
        assertTrue(old.setLastModified(time) && new.setLastModified(time + 60_000))
        assertEquals(KeptFiles.hash("new"), KeptFiles(folder).find(one)?.version)
        assertTrue(old.setLastModified(time + 120_000))
        assertEquals(KeptFiles.hash("old"), KeptFiles(folder).find(one)?.version)
    }
}
