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
package org.simpmusic.fork.spotify.developer

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.simpmusic.fork.spotify.MockSpotify
import org.simpmusic.fork.spotify.MockSpotify.Reply
import org.simpmusic.fork.spotify.MockSpotify.Request
import org.simpmusic.fork.spotify.TestTime
import org.simpmusic.fork.spotify.http.objects
import org.simpmusic.fork.spotify.http.parseObject
import org.simpmusic.fork.spotify.http.text
import java.time.Instant

class TestConnectionStore(var connection: Connection? = null) : ConnectionStore {
    override suspend fun load() = connection

    override suspend fun save(connection: Connection?) {
        this.connection = connection
    }
}

/** A Spotify account behind a [MockSpotify], answering like the Web API of February 2026. */
class TestSpotifyAccount(private val clock: TestTime) {
    class Track(val id: String, val title: String, val artist: String = "Artist", val seconds: Int = 200)

    class Playlist(var name: String, val owner: String = "me", val tracks: MutableList<String> = ArrayList())

    val catalogue = LinkedHashMap<String, Track>()

    /** Track id to the time it was liked, newest first. */
    val liked = LinkedHashMap<String, Long>()
    val playlists = LinkedHashMap<String, Playlist>()

    /** Rows a list claims beyond those it shows: a listing that lost some. */
    var missingRows = 0
    var pageSize = 50

    /** Replaces a track's JSON in every answer. */
    var row: (id: String) -> String? = { null }

    /** Answers instead of the account when it returns something. */
    var trouble: (Request) -> Reply? = { null }

    val server = MockSpotify { trouble(it) ?: answer(it) }
    val url: String get() = server.url

    fun track(id: String, title: String, artist: String = "Artist", seconds: Int = 200) {
        catalogue[id] = Track(id, title, artist, seconds)
    }

    fun like(id: String) {
        val older = liked.toMap() - id
        liked.clear()
        liked[id] = clock.nowMs
        liked += older
    }

    val changes: List<Request> get() = server.requests.filter { it.method != "GET" && it.path.startsWith("/v1") }

    private fun answer(request: Request): Reply {
        val parts = request.path.removePrefix("/v1/").split('/')
        val playlist = if (parts[0] == "playlists") playlists[parts[1]] ?: return Reply(404) else null
        return when {
            request.path == "/v1/me" -> Reply(200, """{"id":"me","display_name":"Me"}""")
            request.path == "/v1/me/tracks" -> page(request, liked.entries.map { (id, at) -> """{"added_at":"${Instant.ofEpochMilli(at)}","track":${json(id)}}""" })
            request.path == "/v1/me/library" -> {
                val ids = request.query["uris"].orEmpty().split(',').map { it.removePrefix("spotify:track:") }
                check(ids.size <= 40)
                if (request.method == "PUT") ids.forEach(::like) else ids.forEach { liked -= it }
                Reply(200, "")
            }
            request.path == "/v1/me/playlists" && request.method == "POST" -> {
                val id = "sp${playlists.size + 1}"
                playlists[id] = Playlist(parseObject(request.body).text("name")!!)
                Reply(201, """{"id":"$id"}""")
            }
            request.path == "/v1/me/playlists" ->
                page(request, playlists.map { (id, it) -> """{"id":"$id","name":"${it.name}","owner":{"id":"${it.owner}"},"collaborative":false}""" })
            request.path == "/v1/search" -> {
                val title = request.query["q"].orEmpty().substringBefore(" artist:")
                check(request.query["limit"]!!.toInt() <= 10)
                Reply(200, """{"tracks":{"items":[${catalogue.values.filter { it.title.lowercase().startsWith(title) }.joinToString(",") { json(it.id) }}]}}""")
            }
            playlist == null -> Reply(404)
            playlist.owner != "me" -> Reply(403, """{"error":{"status":403,"message":"Forbidden"}}""")
            parts.size == 2 && request.method == "PUT" -> Reply(200, "").also { playlist.name = parseObject(request.body).text("name")!! }
            request.method == "GET" -> page(request, playlist.tracks.map { """{"added_at":null,"item":${json(it)}}""" })
            request.method == "POST" -> {
                playlist.tracks += (parseObject(request.body)["uris"] as JsonArray).map { it.jsonPrimitive.content.removePrefix("spotify:track:") }
                Reply(201, """{"snapshot_id":"x"}""")
            }
            else -> {
                playlist.tracks -= parseObject(request.body).objects("items").map { row: JsonObject -> row.text("uri")!!.removePrefix("spotify:track:") }.toSet()
                Reply(200, """{"snapshot_id":"x"}""")
            }
        }
    }

    private fun page(request: Request, rows: List<String>): Reply {
        val from = request.query["offset"]?.toInt() ?: 0
        val to = minOf(from + pageSize, rows.size)
        val next = if (to < rows.size) "\"$url${request.path}?offset=$to\"" else "null"
        return Reply(200, """{"total":${rows.size + missingRows},"next":$next,"items":[${rows.subList(from, to).joinToString(",")}]}""")
    }

    private fun json(id: String): String = row(id) ?: catalogue.getValue(id).let {
        """{"type":"track","uri":"spotify:track:$id","name":"${it.title}","artists":[{"name":"${it.artist}"}],"duration_ms":${it.seconds * 1000},"album":{"name":"Album","images":[]}}"""
    }
}
