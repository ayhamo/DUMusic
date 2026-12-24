/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Test

class ModelFilesTest {
    private val dir = Files.createTempDirectory("models").toFile()

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    @Test
    fun theModelsInTheAppAreTheOnesTheyShouldBe() {
        ModelFiles(dir).ensure()
        assertEquals(
            mapOf(
                "model_beat_this_final0_q8.onnx" to "7801f9c1adfd5ff193f37ececa3320bf1fda1ddee2bf7de341cea4c25ffd0acd",
                "fireredvad_aed.onnx" to "4ec27ccd86b16c38aec043215d5d2e528c07eb3b7bad8f14d636633166cff137",
            ),
            dir.listFiles()!!.associate { it.name to MessageDigest.getInstance("SHA-256").digest(it.readBytes()).joinToString("") { b -> "%02x".format(b) } },
        )
    }

    @Test
    fun aHalfWrittenModelIsNotKept() {
        assertFailsWith<IOException> { ModelFiles(dir) { "half".byteInputStream() }.ensure() }
        assertEquals(emptyList(), dir.listFiles()!!.toList())
    }

    @Test
    fun aBrokenModelIsReplaced() {
        val broken = File(dir, "fireredvad_aed.onnx").apply { writeText("broken") }
        ModelFiles(dir).ensure()
        assertEquals(2_390_544L, broken.length())
    }

    @Test
    fun aModelThatIsThereIsNotWrittenAgain() {
        ModelFiles(dir).ensure()
        ModelFiles(dir) { error("asked for $it") }.ensure()
        assertEquals(2, File(dir.path).listFiles()!!.size)
    }
}
