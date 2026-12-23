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

package org.simpmusic.fork.portable

import com.sun.net.httpserver.HttpServer
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PortableUpdaterTest {
    private val folder = PortableFolder(Files.createTempDirectory("portable").toFile())
    private val served = mutableMapOf<String, ByteArray>()
    private val server =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/") { call ->
                val body = served[call.requestURI.path]
                call.sendResponseHeaders(if (body == null) 404 else 200, body?.size?.toLong() ?: -1)
                call.responseBody.use { if (body != null) it.write(body) }
            }
            start()
        }
    private val updater = PortableUpdater(folder, "http://127.0.0.1:${server.address.port}/latest/update.json", build = 5)

    @AfterTest
    fun cleanUp() {
        server.stop(0)
        folder.root.deleteRecursively()
    }

    @Test
    fun `a newer release is checked, unpacked and left for the next start`() {
        File(folder.data, "song.txt").apply { parentFile.mkdirs() }.writeText("mine")
        serve(build = 6)
        val release = updater.newer()!!
        assertFalse(updater.isWaiting(release))
        val progress = mutableListOf<Int>()
        updater.fetch(release, progress::add)
        assertTrue(updater.isWaiting(release))
        assertEquals("the program", File(folder.new, "lib/app.jar").readText())
        assertEquals(100, progress.last())
        assertEquals(setOf("new"), folder.update.list()!!.toSet())
        assertEquals("mine", File(folder.data, "song.txt").readText())
        assertEquals(setOf("data", "update"), folder.root.list()!!.toSet())
    }

    @Test
    fun `the same or an older build is not offered`() {
        serve(build = 5)
        assertNull(updater.newer())
        serve(build = 4)
        assertNull(updater.newer())
    }

    @Test
    fun `a build that did not start is not offered again, the next one is`() {
        folder.update.mkdirs()
        File(folder.update, "failed.txt").writeText("6\r\n")
        serve(build = 6)
        assertNull(updater.newer())
        serve(build = 7)
        assertEquals(7, updater.newer()?.build)
    }

    @Test
    fun `a changed file is refused and the one already waiting stays`() {
        serve(build = 6)
        updater.fetch(updater.newer()!!)
        val zip = serve(build = 7)
        served["/latest/app.zip"] = zip.copyOf().also { it[zip.size / 2] = (it[zip.size / 2] + 1).toByte() }
        refused(updater.newer()!!)
        served["/latest/app.zip"] = zip.copyOf(zip.size - 1)
        refused(updater.newer()!!)
        served["/latest/app.zip"] = zip + 1
        refused(updater.newer()!!)
        assertEquals("6", File(folder.new, "build.txt").readText())
    }

    @Test
    fun `a zip with missing files, another build or a way out of its folder is refused`() {
        serve(build = 6, files = program(6) - "app/runtime/bin/javaw.exe")
        refused(updater.newer()!!)
        serve(build = 6, files = program(5))
        refused(updater.newer()!!)
        serve(build = 6, files = program(6) + ("app/../../data/song.txt" to "theirs"))
        refused(updater.newer()!!)
        assertFalse(File(folder.data, "song.txt").exists())
        assertFalse(folder.new.exists())
    }

    @Test
    fun `an address without https is refused`() {
        assertFailsWith<IOException> { PortableUpdater(folder, "http://example.invalid/update.json", build = 5).newer() }
    }

    private fun refused(release: Release) {
        assertFailsWith<IOException> { updater.fetch(release) }
        assertFalse(File(folder.update, "download.zip").exists())
        assertFalse(File(folder.update, "unpacked").exists())
    }

    private fun program(build: Int) =
        mapOf(
            "SimpMusic.exe" to "the launcher",
            "app/build.txt" to "$build",
            "app/java.args" to "",
            "app/lib/app.jar" to "the program",
            "app/runtime/bin/javaw.exe" to "java",
        )

    private fun serve(
        build: Int,
        files: Map<String, String> = program(build),
    ): ByteArray {
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use { out ->
            files.forEach { (name, text) ->
                out.putNextEntry(ZipEntry(name))
                out.write(text.toByteArray())
            }
        }
        val bytes = zip.toByteArray()
        val sha256 = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        served["/latest/app.zip"] = bytes
        served["/latest/update.json"] =
            """{"build":$build,"version":"2.9.$build","file":"app.zip","size":${bytes.size},"sha256":"$sha256","later":1}""".toByteArray()
        return bytes
    }
}
