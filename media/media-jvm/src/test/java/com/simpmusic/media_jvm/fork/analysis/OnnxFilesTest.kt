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
package com.simpmusic.media_jvm.fork.analysis

import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnnxFilesTest {
    private val parent = Files.createTempDirectory("onnx").toFile()
    private var opened = 0

    @After
    fun clean() {
        parent.deleteRecursively()
    }

    private fun packed(name: String, content: String, crc: Long) =
        OnnxFiles.Packed(name, content.length.toLong(), crc) {
            opened++
            content.byteInputStream()
        }

    private val first = listOf(packed("a.dll", "one", 1), packed("b.dll", "two", 0xffffffff))

    @Test
    fun theLibrariesAreUnpackedOnceAndMendedWhenDamaged() {
        val dir = OnnxFiles.unpack(first, parent)
        assertEquals("00000001-ffffffff", dir.name)
        assertEquals(listOf("a.dll", "b.dll"), dir.list()!!.sorted())
        assertEquals(dir, OnnxFiles.unpack(first, parent))
        assertEquals(2, opened)
        File(dir, "b.dll").writeText("t")
        OnnxFiles.unpack(first, parent)
        assertEquals("two", File(dir, "b.dll").readText())
        assertEquals(3, opened)
    }

    @Test
    fun anUpdateGetsItsOwnFolderAndOnlyTheOldOneGoes() {
        val old = OnnxFiles.unpack(first, parent)
        val other = File(parent, "something else").apply { mkdirs() }
        val new = OnnxFiles.unpack(listOf(packed("a.dll", "three", 3), packed("b.dll", "two", 0xffffffff)), parent)
        assertFalse(old.exists())
        assertTrue(other.exists())
        assertEquals("three", File(new, "a.dll").readText())
    }

    @Test
    fun theRealJarHasThemWhereTheyAreLookedFor() {
        val files = OnnxFiles.packed()
        assertTrue("${files.map { it.name }}", files.size >= 2)
        val dir = OnnxFiles.unpack(files, parent)
        for (file in files) assertArrayEquals(file.open().use { it.readBytes() }, File(dir, file.name).readBytes())
    }
}
