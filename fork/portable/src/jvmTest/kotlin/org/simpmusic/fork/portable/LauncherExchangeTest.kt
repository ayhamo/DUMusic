/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.portable

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LauncherExchangeTest {
    private val folder = PortableFolder(Files.createTempDirectory("launcher").toFile())
    private val shipped = File(folder.root, "app/launcher/DUMusic.exe").apply { parentFile.mkdirs() }

    @AfterTest
    fun cleanUp() {
        folder.root.deleteRecursively()
    }

    private fun programs(): Map<String, String> = folder.root.listFiles()!!.filter { it.isFile }.associate { it.name to it.readText() }

    @Test
    fun `the new launcher takes the place of the old one, which goes at the next start`() {
        folder.launcher.writeText("old")
        shipped.writeText("new")
        folder.exchangeLauncher()
        assertEquals(mapOf("DUMusic.exe" to "new", "DUMusic.old.exe" to "old"), programs())
        folder.exchangeLauncher()
        assertEquals(mapOf("DUMusic.exe" to "new"), programs())
    }

    @Test
    fun `a version on trial leaves the launcher alone`() {
        folder.launcher.writeText("old")
        shipped.writeText("new")
        File(folder.update, "old").mkdirs()
        folder.exchangeLauncher()
        assertEquals(mapOf("DUMusic.exe" to "old"), programs())
    }

    @Test
    fun `an exchange that was cut off is finished`() {
        File(folder.root, "DUMusic.old.exe").writeText("old")
        File(folder.root, "DUMusic.new.exe").writeText("ne")
        shipped.writeText("new")
        folder.exchangeLauncher()
        assertEquals("new", folder.launcher.readText())
    }

    @Test
    fun `a version without a launcher of its own changes nothing`() {
        folder.launcher.writeText("old")
        folder.exchangeLauncher()
        assertEquals(mapOf("DUMusic.exe" to "old"), programs())
    }
}
