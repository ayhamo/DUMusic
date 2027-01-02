/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons

import com.sun.net.httpserver.HttpServer
import java.net.InetAddress
import java.io.IOException
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.simpmusic.fork.addons.net.AddonFailure
import org.simpmusic.fork.addons.net.JsonGet
import org.simpmusic.fork.addons.net.Links
import org.simpmusic.fork.addons.net.OkHttpWire
import org.simpmusic.fork.addons.net.SafeGet
import org.simpmusic.fork.addons.net.SharedCalls
import org.simpmusic.fork.addons.net.ThisMachine

class NetTest {
    private val far = "https://addon.example/key"

    @Test
    fun everySpellingOfThisMachine() {
        listOf("localhost", "a.localhost", "LOCALHOST.", "127.0.0.1", "127.1", "2130706433", "0x7f.1", "0177.0.0.1", "0", "0.0.0.0", "::1", "[::1]", "::", "::ffff:127.0.0.1", "::127.0.0.1")
            .forEach { assertTrue(ThisMachine.holds(it), it) }
        listOf("example.com", "128.0.0.1", "10.0.0.1", "127.example.com", "::2", "2606:4700::1111").forEach { assertFalse(ThisMachine.holds(it), it) }
    }

    @Test
    fun onlyHttpsOpensAndNeverThisMachine() {
        assertNull(Links.refusal("https://cdn.example/x"))
        listOf("http://cdn.example/x", "http://192.168.0.5/x", "http://nas.local/x", "http://127.0.0.1/x", "http://localhost/x", "file:///etc/passwd")
            .forEach { assertEquals("not https", Links.refusal(it), it) }
        assertEquals("points at this machine", Links.refusal("https://127.1/x"))
    }

    @Test
    fun theTestSwitchOpensThisComputerAlone() = withLocalServer {
        assertNull(Links.refusal("http://localhost:8799/x"))
        assertNull(Links.refusal("http://127.0.0.1:8799/x"))
        assertEquals("not https", Links.refusal("http://192.168.0.5/x"))
        assertEquals("not https", Links.refusal("http://cdn.example/x"))
    }

    private fun withLocalServer(test: () -> Unit) {
        Links.localTestServer = true
        try {
            test()
        } finally {
            Links.localTestServer = false
        }
    }

    @Test
    fun aFailureNobodyWaitedForIsNotKept() = runBlocking {
        val work = SupervisorJob()
        val calls = SharedCalls<String, Int>(CoroutineScope(work + Dispatchers.Default), 60_000) { 0 }
        val begun = CompletableDeferred<Unit>()
        val fail = CompletableDeferred<Unit>()
        val waiting = launch(Dispatchers.Default) {
            calls.get("a") {
                begun.complete(Unit)
                fail.await()
                throw AddonFailure.down("no connection")
            }
        }
        begun.await()
        waiting.cancelAndJoin()
        val running = work.children.toList()
        fail.complete(Unit)
        running.joinAll()
        assertEquals(1, calls.get("a") { 1 })
        assertEquals(1, calls.get("a") { 2 })
    }

    private fun get(net: FakeNet, url: String, headers: Map<String, String> = emptyMap()) = runBlocking { SafeGet(net).get(url, headers, 1000, 5000) }

    @Test
    fun everyRedirectIsJudgedBeforeItIsAsked() {
        val net = FakeNet()
        fun redirect(from: String, target: String) = net.on(from) { FakeNet.Answer(302, headers = mapOf("Location" to target)) }
        redirect("a.example/plain", "http://cdn.example/x")
        redirect("a.example/here", "https://[::ffff:127.0.0.1]/x")
        redirect("a.example/loop", "/loop")
        redirect("a.example/good", "https://b.example/file")
        net.file("b.example/file", byteArrayOf(1, 2, 3))
        assertEquals("redirected: not https", assertFailsWith<AddonFailure> { get(net, "https://a.example/plain") }.message)
        assertEquals("redirected: points at this machine", assertFailsWith<AddonFailure> { get(net, "https://a.example/here") }.message)
        assertEquals(0, net.count("cdn.example") + net.count("ffff"))
        assertEquals("redirected too many times", assertFailsWith<AddonFailure> { get(net, "https://a.example/loop") }.message)
        assertEquals(6, net.count("/loop"))
        assertEquals(3, get(net, "https://a.example/good", mapOf("Authorization" to "k", "X-Key" to "k")).body.size)
        assertEquals(setOf("X-Key"), net.asked.last().headers.keys)
    }

    @Test
    fun aBusyAddonIsAskedAgainTwice() {
        val net = FakeNet()
        val waits = mutableListOf<Long>()
        var clock = 0L
        val json = JsonGet(SafeGet(net), { clock }) { waits += it; clock += it }
        net.on("addon.example") { FakeNet.Answer(429, headers = if (net.asked.size == 1) mapOf("Retry-After" to "1.5") else emptyMap()) }
        assertEquals(429, assertFailsWith<AddonFailure> { runBlocking { json.get(Addon("1", far), "$far/search") } }.status)
        assertEquals(3, net.asked.size)
        assertEquals(listOf(1500L, 1000L), waits)
    }

    @Test
    fun aLostConnectionOrAServersTroubleIsAskedAgainTwiceButNeverAStream() {
        fun waits(part: String = "search", retry: Boolean = true, answer: (Int) -> FakeNet.Answer): List<Long> {
            val net = FakeNet()
            val waits = mutableListOf<Long>()
            net.on("addon.example") { answer(net.asked.size) }
            var clock = 0L
            val json = JsonGet(SafeGet(net), { clock }) { waits += it; clock += it }
            runBlocking { runCatching { json.get(Addon("1", far), "$far/$part", retry) } }
            assertEquals(waits.size + 1, net.asked.size)
            return waits
        }
        val lost: (Int) -> FakeNet.Answer = { throw IOException("lost") }
        assertEquals(listOf(500L, 1000L), waits(answer = lost))
        assertEquals(listOf(500L, 1000L), waits { FakeNet.Answer(522) })
        assertEquals(listOf(500L), waits { if (it == 1) FakeNet.Answer(503) else FakeNet.Answer(body = "{}".toByteArray()) })
        assertEquals(listOf(3000L, 3000L), waits { FakeNet.Answer(503, headers = mapOf("Retry-After" to "3")) })
        assertEquals(emptyList(), waits { FakeNet.Answer(503, headers = mapOf("Retry-After" to "60")) })
        // A busy addon's tries are its own.
        assertEquals(listOf(500L, 500L), waits { if (it == 1) FakeNet.Answer(503) else if (it == 2) FakeNet.Answer(429) else FakeNet.Answer(body = "{}".toByteArray()) })
        assertEquals(emptyList(), waits { FakeNet.Answer(501) })
        assertEquals(emptyList(), waits { FakeNet.Answer(404) })
        assertEquals(emptyList(), waits { throw SocketTimeoutException() })
        assertEquals(emptyList(), waits("stream", retry = false, answer = lost))
        assertEquals(emptyList(), waits("stream", retry = false) { FakeNet.Answer(503) })
    }

    @Test
    fun aCountedRequestIsNeverSentTwiceByTheClientItself() {
        /** Answers the first request and hangs up on every later one, without a word. */
        fun asked(once: Boolean): Int = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            val asked = AtomicInteger()
            thread(isDaemon = true) {
                runCatching {
                    while (true) server.accept().use { socket ->
                        val lines = socket.getInputStream().bufferedReader()
                        while (true) {
                            if (generateSequence { lines.readLine() }.takeWhile { it.isNotEmpty() }.count() == 0) break
                            if (asked.incrementAndGet() > 1) break
                            socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\n{}".toByteArray())
                        }
                    }
                }
            }
            val wire = OkHttpWire(OkHttpClient(), once)
            val url = "http://127.0.0.1:${server.localPort}/"
            runBlocking {
                assertEquals(200, wire.get(url, emptyMap(), 100).status)
                assertFailsWith<IOException> { wire.get(url, emptyMap(), 100) }
            }
            asked.get()
        }
        assertTrue(asked(once = false) > 2)
        assertEquals(2, asked(once = true))
    }

    @Test
    fun aWaitThatGrewWhileItWasSleptOutIsWaitedOutToo() {
        val net = FakeNet()
        var clock = 0L
        val retryAfter = ArrayDeque(listOf("1", "3"))
        net.on("addon.example") { retryAfter.removeFirstOrNull()?.let { FakeNet.Answer(429, headers = mapOf("Retry-After" to it)) } ?: FakeNet.Answer(body = "{}".toByteArray()) }
        val waits = mutableListOf<Long>()
        lateinit var json: JsonGet
        json = JsonGet(SafeGet(net), { clock }) {
            waits += it
            clock += it
            // as the sleep ends, another request is told to wait longer
            if (waits.size == 1) runCatching { json.get(Addon("1", far), "$far/stream", retry = false) }
        }
        runBlocking { json.get(Addon("1", far), "$far/search") }
        assertEquals(listOf(1000L, 3000L), waits)
        assertEquals(3, net.asked.size)
    }

    @Test
    fun anAddonBusyForLongIsLeftAloneAtOnce() {
        val start = 3_000_000_000_000L
        for ((value, free) in listOf("30" to 30, "Sat, 24 Jan 2065 05:20:40 GMT" to 40, "3600" to 60)) {
            var clock = start
            val net = FakeNet()
            val waits = mutableListOf<Long>()
            val json = JsonGet(SafeGet(net), { clock }) { waits += it; clock += it }
            net.on("addon.example") { FakeNet.Answer(if (net.asked.size == 1) 429 else 200, "{}".toByteArray(), if (net.asked.size == 1) mapOf("Retry-After" to value) else emptyMap()) }
            fun ask() = runBlocking { json.get(Addon("1", far), "$far/search") }
            assertEquals(429, assertFailsWith<AddonFailure> { ask() }.status, value)
            val left = assertFailsWith<AddonFailure> { ask() }
            assertEquals(AddonFailure.Kind.LIMIT to "asked too often, free in $free s", left.kind to left.message, value)
            assertEquals(1 to 0, net.asked.size to waits.size, value)
            clock += (free - 5) * 1000L
            ask()
            assertEquals(listOf(5000L), waits, "$value: the last seconds are waited out")
        }
    }

    @Test
    fun aNameThatResolvesToThisMachineIsRefused() {
        val dns = object : Dns {
            override fun lookup(hostname: String) = listOf(InetAddress.getByAddress(hostname, byteArrayOf(127, 0, 0, 1)))
        }
        val wire = OkHttpWire(OkHttpClient.Builder().dns(dns).build())
        val failure = assertFailsWith<AddonFailure> { runBlocking { SafeGet(wire).get("https://sneaky.example/", emptyMap(), 10, 5000) } }
        assertEquals("no connection (UnknownHostException)", failure.message)
    }

    /** The whole way over real HTTP, against an addon on this machine as in prototype/test/addon.py. */
    @Test
    fun aRealServer() = withLocalServer {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val base = "http://127.0.0.1:${server.address.port}"
        val flac = TestFiles.flac(200)
        val agents = mutableSetOf<String?>()
        server.createContext("/") { x ->
            agents += x.requestHeaders.getFirst("User-Agent")
            val range = x.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.split('-')?.map { it.toInt() }
            val body = when (x.requestURI.path) {
                "/manifest.json" -> """{"id":"mock","name":"Mock","resources":["search","stream"]}""".toByteArray()
                "/search" -> """{"tracks":[{"id":"a/b ?","title":"Blinding Lights","artist":"The Weeknd","duration":200.2}]}""".toByteArray()
                "/stream/a/b ?" -> """{"url":"$base/moved","format":"FLAC","headers":{"X-Key":"k"}}""".toByteArray()
                "/file" -> flac.copyOfRange(range!![0], range[1] + 1)
                else -> null
            }
            when {
                x.requestURI.path == "/moved" -> {
                    x.responseHeaders.add("Location", "/file")
                    x.sendResponseHeaders(302, -1)
                }
                body == null || (x.requestURI.path == "/file" && x.requestHeaders.getFirst("X-Key") != "k") -> x.sendResponseHeaders(404, -1)
                else -> {
                    if (range != null) x.responseHeaders.add("Content-Range", "bytes ${range[0]}-${range[1]}/${flac.size}")
                    x.sendResponseHeaders(if (range != null) 206 else 200, body.size.toLong())
                    x.responseBody.write(body)
                }
            }
            x.close()
        }
        server.start()
        try {
            val resolver = AddonResolver(OkHttpClient(), CoroutineScope(SupervisorJob() + Dispatchers.IO))
            val outcome = runBlocking { resolver.open(listOf(Addon("1", base)), Song("v", "Blinding Lights", "The Weeknd", 200.0)) }
            val copy = assertNotNull(outcome.copy, outcome.reports.toString())
            assertEquals(listOf<Any?>("Mock", "flac", 16, flac.size.toLong(), true), listOf(copy.addonName, copy.format.codec, copy.format.bitDepth, copy.sizeBytes, copy.verified))
            assertTrue(agents.single()!!.contains("Firefox"))
        } finally {
            server.stop(0)
        }
    }
}
