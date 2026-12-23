/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.developer

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket

/** Waits on this device for the browser to come back from Spotify's sign-in page. */
class BrowserAnswer(private val port: Int = ConnectionRequest.PORT) {
    /**
     * Calls [onReady] once it listens (open the browser then), and returns Spotify's answer to [request]. Cancel it to
     * stop waiting. Throws [IOException] when another program holds the port.
     */
    suspend fun await(request: ConnectionRequest, page: String, onReady: () -> Unit): ConnectionRequest.Answer =
        withContext(Dispatchers.IO) {
            ServerSocket(port, 4, InetAddress.getByName("127.0.0.1")).use { server ->
                server.soTimeout = 500 // so that a cancelled wait ends
                onReady()
                while (currentCoroutineContext().isActive) {
                    val answer = accept(server)?.use { read(it, request, page) }
                    if (answer != null && answer != ConnectionRequest.Answer.NotOurs) return@use answer
                }
                throw CancellationException("stopped waiting")
            }
        }

    private fun accept(server: ServerSocket): Socket? = try {
        server.accept()
    } catch (_: IOException) {
        null
    }

    private fun read(socket: Socket, request: ConnectionRequest, page: String): ConnectionRequest.Answer? = try {
        socket.soTimeout = 2_000
        // "GET /callback?code=…&state=… HTTP/1.1"
        val target = socket.getInputStream().bufferedReader().readLine().orEmpty().split(' ').getOrNull(1).orEmpty()
        val isCallback = target.substringBefore('?') == "/callback"
        val body = (if (isCallback) page else "").toByteArray()
        val status = if (isCallback) "200 OK" else "404 Not Found"
        socket.getOutputStream().apply {
            write("HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(body)
            flush()
        }
        if (isCallback) request.codeIn(target.substringAfter('?', "")) else null
    } catch (_: IOException) {
        null
    }
}
