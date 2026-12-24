/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.sun.jna.Library
import com.sun.jna.Native
import org.junit.Assume.assumeTrue
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

/** Each in a Java process of its own, because a library once loaded stays. Linux tells what a process has loaded. */
class OnnxReportsTest {
    @Test
    fun `reports are off before the library is loaded`() = assertEquals("before=false,null after=true,1", child("works"))

    @Test
    fun `without the switch the library is not loaded`() = assertEquals("before=false,null after=false,null", child("fails"))

    private fun child(how: String): String {
        assumeTrue(File("/proc/self/maps").exists())
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process =
            ProcessBuilder(java, "-cp", System.getProperty("java.class.path"), "fork.analysis.OnnxReportsTestKt", modelFolder().path, how)
                .apply { environment().remove(OnnxReports.VARIABLE) }
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
        val said = process.inputStream.bufferedReader().readText()
        process.waitFor(60, TimeUnit.SECONDS)
        return said.lines().last { it.startsWith("before=") }
    }
}

private interface C : Library {
    fun getenv(name: String): String?
}

private fun state(): String {
    val loaded = File("/proc/self/maps").readText().contains("libonnxruntime")
    return "$loaded,${Native.load("c", C::class.java).getenv(OnnxReports.VARIABLE)}"
}

fun main(args: Array<String>) {
    val before = state()
    if (args[1] == "fails") OnnxModels.reportsOff = { error("refused") }
    try {
        OnnxModels(File(args[0], "model_beat_this_final0_q8.onnx"), File("none")).use { it.beats.run(FloatArray(128 * 10), 10) }
    } catch (e: Throwable) {
        if (args[1] == "works") throw e
    }
    println("before=$before after=${state()}")
}
