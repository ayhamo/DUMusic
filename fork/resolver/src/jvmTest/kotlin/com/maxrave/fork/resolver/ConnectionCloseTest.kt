/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.resolver

import com.maxrave.ktorext.getEngine
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals

/** YouTube refuses visionOS on a used connection, so InnerTubeX's "Connection: close" has to work through the app's engine. */
class ConnectionCloseTest {
    @Test
    fun theAppsEngineDropsAConnectionWhenAskedTo() {
        val seen = CopyOnWriteArrayList<Pair<Int, String?>>()
        ServerSocket(0, 5, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) { serve(server, seen) }
            HttpClient(getEngine()).use { http ->
                runBlocking {
                    val url = "http://127.0.0.1:${server.localPort}/"
                    http.get(url).bodyAsText()
                    http.get(url) { header(HttpHeaders.Connection, "close") }.bodyAsText()
                    http.get(url).bodyAsText()
                }
            }
        }
        // An ordinary request leaves its connection open for the next one, a closing one does not.
        assertEquals(listOf(1, 1, 2), seen.map { it.first })
        assertEquals("close", seen[1].second)
    }

    /** Answers every request and never closes a connection itself, so only the app's side can. */
    private fun serve(
        server: ServerSocket,
        seen: MutableList<Pair<Int, String?>>,
    ) {
        var connections = 0
        try {
            while (true) {
                val socket = server.accept()
                val number = ++connections
                thread(isDaemon = true) {
                    val lines = socket.getInputStream().bufferedReader()
                    while (true) {
                        val request = generateSequence { lines.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                        if (request.isEmpty()) break
                        seen += number to request.firstOrNull { it.startsWith("Connection:", ignoreCase = true) }?.substringAfter(':')?.trim()?.lowercase()
                        socket.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok".toByteArray())
                    }
                }
            }
        } catch (_: SocketException) {
            // The test is over.
        }
    }
}
