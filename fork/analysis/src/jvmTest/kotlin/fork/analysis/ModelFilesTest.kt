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
                "model_vocals_umxhq_int8.onnx" to "a2be987b55a29bc149d3a6ae99b08175d81f85ee292a8ea21f96c3a473bc94cb",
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
    fun aModelThatIsThereIsNotWrittenAgain() {
        ModelFiles(dir).ensure()
        ModelFiles(dir) { error("asked for $it") }.ensure()
        assertEquals(2, File(dir.path).listFiles()!!.size)
    }
}
