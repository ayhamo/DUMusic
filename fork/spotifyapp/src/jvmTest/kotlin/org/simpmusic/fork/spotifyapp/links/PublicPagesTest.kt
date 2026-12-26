/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.links

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotifyapp.readMusicLink
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class PublicPagesTest {
    private val id = "4uLU6hMCjMI75M1A2tKUQC"
    private val asked = ArrayList<String>()

    private fun pages(vararg answers: Pair<String, Answer>) = PublicPages { address ->
        asked += address
        answers.toMap()[address] ?: Answer(404)
    }

    @Test
    fun `a short link is followed only to its music`() = runBlocking {
        val short = readMusicLink("https://spotify.link/abc")!!
        val pages = pages(
            "https://spotify.link/abc" to Answer(307, "https://spotify.link/def"),
            "https://spotify.link/def" to Answer(302, "https://open.spotify.com/track/$id?si=1"),
        )
        assertEquals("https://open.spotify.com/track/$id", pages.follow(short)?.address)
        assertEquals(listOf("https://spotify.link/abc", "https://spotify.link/def"), asked)
        assertNull(pages().follow(short))
    }

    @Test
    fun `redirects stay on the named sites`() = runBlocking {
        val home = "https://music.apple.com/us/playlist/x/pl.1"
        assertEquals("page", pages(home to Answer(301, "/us/playlist/name/pl.1"), "https://music.apple.com/us/playlist/name/pl.1" to Answer(200, body = "page")).read(home))
        asked.clear()
        listOf("https://evil.example/", "http://music.apple.com/x", "https://music.apple.com:444/x", "https://a@music.apple.com/x", "//evil.example/x", "file:///etc/passwd").forEach { to ->
            assertFailsWith<IllegalStateException>(to) { runBlocking { pages(home to Answer(302, to)).read(home) } }
        }
        assertEquals(setOf(home), asked.toSet())
    }

    @Test
    fun `endless redirects end and missing pages are missing`() = runBlocking {
        val home = "https://music.apple.com/a"
        assertFailsWith<IllegalStateException> { runBlocking { pages(home to Answer(302, home)).read(home) } }
        assertEquals(5, asked.size)
        assertNull(pages().read(home))
        assertFailsWith<IllegalStateException> { runBlocking { pages(home to Answer(429)).read(home) } }
        Unit
    }

    @Test
    fun `a page that is too long isn't read, a redirect isn't followed and no cookie is sent back`() {
        val cookies = ArrayList<String?>()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { call ->
            cookies += call.requestHeaders.getFirst("Cookie")
            call.responseHeaders.add("Set-Cookie", "a=b")
            if (call.requestURI.path == "/moved") {
                call.responseHeaders.add("Location", "/elsewhere")
                call.sendResponseHeaders(302, -1)
            } else {
                val body = ByteArray(call.requestURI.path.drop(1).toInt()) { 'x'.code.toByte() }
                call.sendResponseHeaders(200, 0)
                runCatching { call.responseBody.write(body) }
            }
            call.close()
        }
        server.start()
        try {
            val home = "http://127.0.0.1:${server.address.port}"
            runBlocking {
                val web = PublicWeb(mostBytes = 1_000)
                assertEquals(1_000, web.ask("$home/1000").body.length)
                assertFailsWith<IllegalStateException> { runBlocking { web.ask("$home/1001") } }
                assertEquals("/elsewhere", web.ask("$home/moved").location)
            }
            assertEquals(listOf<String?>(null, null, null), cookies)
        } finally {
            server.stop(0)
        }
    }
}
