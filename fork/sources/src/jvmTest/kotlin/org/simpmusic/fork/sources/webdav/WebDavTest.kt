/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.webdav

import okhttp3.Credentials
import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.MockServer
import org.simpmusic.fork.sources.MockServer.Companion.file
import org.simpmusic.fork.sources.MockServer.Reply
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.audio
import org.simpmusic.fork.sources.bytes
import org.simpmusic.fork.sources.files.FileSource
import org.simpmusic.fork.sources.http.forSources
import org.simpmusic.fork.sources.http.webAddress
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.readerBytes
import org.simpmusic.fork.sources.tags.isImage
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WebDavTest {
    private val files = mapOf(
        "Ä b/a#1?.flac" to audio("full.flac"),
        "Ä b/a#1?.lrc" to "[00:01.00]mine".encodeToByteArray(),
        "x.mp3" to audio("v23.mp3"),
        "empty.mp3" to ByteArray(0),
    )

    /** Serves [files] below `/dav/My Music`, as Nextcloud and Apache do. */
    private fun server(ranges: Boolean = true) = MockServer { request ->
        val path = request.url.pathSegments.filter { it.isNotEmpty() }.drop(2).joinToString("/")
        when {
            request.header("Authorization") != Credentials.basic("me", "pässword", Charsets.UTF_8) -> Reply(401)
            request.method == "PROPFIND" -> Reply(207, listing(path).encodeToByteArray())
            path !in files -> MockServer.notFound()
            ranges -> file(files.getValue(path), request)
            else -> Reply(200, files.getValue(path))
        }
    }

    private fun listing(folder: String): String {
        val inside = files.filterKeys { folder.isEmpty() || it.startsWith("$folder/") }
            .map { (path, bytes) -> path.removePrefix("$folder/") to bytes.size }
            .groupBy { it.first.substringBefore('/') }
        val rows = inside.map { (name, below) ->
            val isFolder = below.any { '/' in it.first }
            val type = if (isFolder) "<d:collection/>" else ""
            val size = if (isFolder) "" else "<d:getcontentlength>${below.single().second}</d:getcontentlength>"
            row(if (folder.isEmpty()) name else "$folder/$name", isFolder, "<d:resourcetype>$type</d:resourcetype>$size")
        }
        return """<d:multistatus xmlns:d="DAV:">${row(folder, true, "<d:resourcetype><d:collection/></d:resourcetype>")}${rows.joinToString("")}</d:multistatus>"""
    }

    private fun row(path: String, isFolder: Boolean, properties: String): String {
        val url = webAddress("http://h/dav/My Music").newBuilder().apply { path.split('/').filter { it.isNotEmpty() }.forEach(::addPathSegment) }.build()
        return "<d:response><d:href>${url.encodedPath}${if (isFolder && path.isNotEmpty()) "/" else ""}</d:href><d:propstat><d:prop>$properties" +
            "<d:getlastmodified>Mon, 21 Dec 2026 10:00:00 GMT</d:getlastmodified></d:prop></d:propstat></d:response>"
    }

    private fun tree(server: MockServer, password: String = "pässword") =
        WebDavTree(webAddress("${server.url}/dav/My Music"), "me", password, OkHttpClient().forSources())

    @Test
    fun `lists and reads a library`() = inTemporaryFolder { folder ->
        server().use { server ->
            val source = FileSource(SourceInfo("w", SourceKind.WebDav, "Cloud"), tree(server), File(folder, "i"))
            source.check()
            assertEquals(3, source.scan.run().songs)
            val flac = source.songs().items.single { it.file.extension == "flac" }
            assertEquals("Ä b/a#1?.flac", flac.key.item)
            assertEquals("Größe – 大", flac.title)
            assertEquals("mine", source.lyrics.lyrics(flac.key)!!.lines.single().text)
            assertTrue(isImage(source.cover(flac.cover!!).readerBytes()))

            val stream = assertIs<MediaLocation.Http>(source.stream(flac.key))
            assertTrue(stream.url.endsWith("/dav/My%20Music/%C3%84%20b/a%231%3F.flac"), stream.url)
            assertEquals(setOf("Authorization"), stream.headers.keys)
            assertFalse("Basic" in stream.toString() || "http:" in stream.toString())

            val before = server.requests.size
            assertEquals(0, source.scan.run().filesRead)
            assertTrue(server.requests.drop(before).all { it.method == "PROPFIND" })
            assertTrue(server.requests.filter { it.method == "PROPFIND" }.all { it.header("Depth") == "1" })
        }
    }

    @Test
    fun `a server without ranges still gives the start of a file`() {
        server(ranges = false).use { server ->
            assertContentEquals(files["x.mp3"], tree(server).open("x.mp3").bytes())
            assertEquals(0, tree(server).open("empty.mp3").length)
        }
        server().use { assertEquals(0, tree(it).open("empty.mp3").length) }
    }

    @Test
    fun `long files are read in parts`() {
        val long = ByteArray(300_000) { it.toByte() }
        MockServer { file(long, it) }.use { server ->
            assertContentEquals(long, tree(server).open("x").bytes())
            assertEquals(2, server.requests.size)
        }
    }

    @Test
    fun `an address in an answer is only a path`() {
        val tree = WebDavTree(webAddress("https://me:pw@cloud.example/dav/m"), "me", "pw", OkHttpClient())
        assertEquals("a b/c.mp3", tree.pathOf("/dav/m/a%20b/c.mp3"))
        assertEquals("c.mp3", tree.pathOf("http://inside:8080/dav/m/c.mp3"))
        assertEquals("", tree.pathOf("/dav/m/"))
        for (other in listOf("/dav/other/c.mp3", "/dav/m/../x", "/dav/m/a%2F..%2Fb", "/dav", "mailto:x")) assertNull(tree.pathOf(other), other)
        val location = assertIs<MediaLocation.Http>(tree.location("c.mp3", "key"))
        assertEquals("https://cloud.example/dav/m/c.mp3", location.url)
    }

    @Test
    fun `without a name no login is sent`() {
        val location = WebDavTree(webAddress("h.example"), "", "", OkHttpClient()).location("a", "k") as MediaLocation.Http
        assertEquals(emptyMap(), location.headers)
    }

    @Test
    fun `failures say what to do and never the login`() {
        server().use { server ->
            val wrong = assertProblem(Problem.Login) { tree(server, "wr0ng").list("") }
            assertFalse("wr0ng" in "$wrong ${wrong.detail}")
            assertProblem(Problem.NotFound) { tree(server).open("missing.mp3") }
        }
        MockServer { Reply("<html></html>") }.use { assertProblem(Problem.Server) { tree(it).list("") } }
        MockServer { Reply(500) }.use { assertProblem(Problem.Server) { tree(it).list("") } }
        val closed = MockServer { Reply(200) }.also { it.close() }
        val gone = assertProblem(Problem.Unreachable) { tree(closed).list("") }
        assertNull(gone.cause)
        assertProblem(Problem.Address) { webAddress("not an address!") }
    }

    @Test
    fun `the login doesn't follow a redirect`() {
        MockServer { Reply(200) }.use { elsewhere ->
            MockServer { Reply(302, headers = mapOf("Location" to elsewhere.url)) }.use { server ->
                assertProblem(Problem.Address) { tree(server).list("") }
                assertEquals(0, elsewhere.requests.size)
            }
        }
    }
}
