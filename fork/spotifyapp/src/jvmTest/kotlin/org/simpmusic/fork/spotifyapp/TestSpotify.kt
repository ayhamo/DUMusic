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
package org.simpmusic.fork.spotifyapp

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.ktor.http.parseQueryString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.Closeable
import java.net.InetSocketAddress
import java.util.Collections

/** Spotify's Web API and sign-in on this machine: a small account, with the calls the sync makes. No real Spotify and no Premium. */
class TestSpotify : Closeable {
    class Playlist(val name: String, val owner: String = "me", val ids: MutableList<String> = ArrayList())

    /** Track id to title. */
    val titles = LinkedHashMap<String, String>()
    val liked = ArrayList<String>()
    val playlists = LinkedHashMap<String, Playlist>()

    /** What changed the account. */
    val changes: MutableList<String> = Collections.synchronizedList(ArrayList<String>())

    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange -> exchange.use(::handle) }
        start()
    }
    val url = "http://127.0.0.1:${server.address.port}"

    fun song(id: String, title: String) = id.also { titles[it] = title }

    private fun handle(call: HttpExchange) {
        val path = call.requestURI.path.removePrefix("/v1")
        val query = parseQueryString(call.requestURI.rawQuery.orEmpty())
        val body = call.requestBody.readBytes().decodeToString()
        val method = call.requestMethod
        if (method != "GET" && path != "/token") changes += "$method $path"
        val from = query["offset"]?.toInt() ?: 0
        val list = path.split('/').getOrNull(2)?.let { playlists[it] }
        val answer = when {
            path == "/token" -> """{"access_token":"secret-access","refresh_token":"secret-refresh","expires_in":3600,"token_type":"Bearer"}"""
            path == "/me" -> """{"id":"me","display_name":"Me"}"""
            path == "/me/tracks" -> page(path, from, liked.map { """{"added_at":"2020-01-01T00:00:00Z","track":${track(it)}}""" })
            path == "/me/library" -> {
                val ids = query["uris"].orEmpty().split(',').map { it.removePrefix("spotify:track:") }
                if (method == "PUT") liked.addAll(0, ids.reversed()) else liked -= ids.toSet()
                "{}"
            }
            path == "/me/playlists" && method == "POST" -> {
                val id = "sp${playlists.size + 1}"
                playlists[id] = Playlist(Json.parseToJsonElement(body).jsonObject.getValue("name").jsonPrimitive.content)
                """{"id":"$id"}"""
            }
            path == "/me/playlists" ->
                page(path, from, playlists.map { (id, it) -> """{"id":"$id","name":"${it.name}","owner":{"id":"${it.owner}"},"collaborative":false}""" })
            path == "/search" -> """{"tracks":{"items":[]}}"""
            list != null && method == "POST" -> {
                list.ids += Json.parseToJsonElement(body).jsonObject.getValue("uris").jsonArray.map { it.jsonPrimitive.content.removePrefix("spotify:track:") }
                "{}"
            }
            list != null -> page(path, from, list.ids.map { """{"added_at":null,"item":${track(it)}}""" })
            else -> null
        }
        val bytes = answer.orEmpty().encodeToByteArray()
        call.sendResponseHeaders(if (answer == null) 404 else 200, if (bytes.isEmpty()) -1 else bytes.size.toLong())
        call.responseBody.write(bytes)
    }

    private fun page(path: String, from: Int, rows: List<String>): String {
        val to = minOf(from + 50, rows.size)
        val next = if (to < rows.size) "\"$url/v1$path?offset=$to\"" else "null"
        return """{"total":${rows.size},"next":$next,"items":[${rows.subList(from, to).joinToString(",")}]}"""
    }

    private fun track(id: String) =
        """{"type":"track","uri":"spotify:track:$id","name":"${titles.getValue(id)}","artists":[{"name":"Artist"}],"duration_ms":200000,"album":{"name":"Album","images":[]}}"""

    override fun close() = server.stop(0)
}
