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

import io.ktor.http.HttpMethod
import io.ktor.http.encodeURLParameter
import io.ktor.http.encodeURLPathPart
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.addJsonObject
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.http.long
import org.simpmusic.fork.spotify.http.obj
import org.simpmusic.fork.spotify.http.objects
import org.simpmusic.fork.spotify.http.parseObject
import org.simpmusic.fork.spotify.http.text
import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.model.SpotifyPlaylist
import org.simpmusic.fork.spotify.model.SpotifySong

/** The calls the sync needs from Spotify's Web API, in the shape it has had since February 2026. */
class DeveloperApi(private val account: DeveloperAccount) {
    suspend fun likedSongs(): Listing<SpotifySong> =
        listing("/me/tracks?limit=50", ::isNoSong) { DeveloperAnswers.song(trackOf(it), it.text("added_at")) }

    suspend fun like(uris: List<String>) = library(HttpMethod.Put, uris)

    suspend fun unlike(uris: List<String>) = library(HttpMethod.Delete, uris)

    private suspend fun library(method: HttpMethod, uris: List<String>) {
        uris.chunked(40).forEach { account.send(method, "/me/library?uris=" + it.joinToString(",").encodeURLParameter()) }
    }

    suspend fun playlists(): Listing<SpotifyPlaylist> = listing("/me/playlists?limit=50", read = DeveloperAnswers::playlist)

    /** Null when it doesn't exist (any more). Only the user's own and shared playlists can be read; others are refused. */
    suspend fun playlistSongs(id: String): Listing<SpotifySong>? = try {
        listing("${playlist(id)}/items?limit=50&additional_types=track", ::isNoSong) {
            DeveloperAnswers.song(trackOf(it), it.text("added_at"))
        }
    } catch (_: SpotifyException.NotFound) {
        null
    }

    /** A private playlist; returns its id. */
    suspend fun createPlaylist(name: String): String {
        val body = buildJsonObject {
            put("name", name)
            put("public", false)
        }
        return parseObject(account.send(HttpMethod.Post, "/me/playlists", body.toString())).text("id")
            ?: throw SpotifyException.UnknownAnswer("no playlist id")
    }

    suspend fun renamePlaylist(id: String, name: String) {
        account.send(HttpMethod.Put, playlist(id), buildJsonObject { put("name", name) }.toString())
    }

    suspend fun addToPlaylist(id: String, uris: List<String>) = uris.chunked(100).forEach { some ->
        val body = buildJsonObject { putJsonArray("uris") { some.forEach { add(it) } } }
        account.send(HttpMethod.Post, "${playlist(id)}/items", body.toString())
    }

    suspend fun removeFromPlaylist(id: String, uris: List<String>) = uris.chunked(100).forEach { some ->
        val body = buildJsonObject { putJsonArray("items") { some.forEach { uri -> addJsonObject { put("uri", uri) } } } }
        account.send(HttpMethod.Delete, "${playlist(id)}/items", body.toString())
    }

    suspend fun search(query: String): List<SpotifySong> {
        val answer = parseObject(account.send(HttpMethod.Get, "/search?type=track&limit=10&q=" + query.encodeURLParameter()))
        val tracks = answer.obj("tracks") ?: throw SpotifyException.UnknownAnswer("no search result")
        return tracks.objects("items").mapNotNull { DeveloperAnswers.song(it, addedAt = null) }.filter { it.title.isNotBlank() }
    }

    private fun trackOf(row: JsonObject): JsonObject? = row.obj("item") ?: row.obj("track")

    private fun isNoSong(row: JsonObject) = DeveloperAnswers.isNoSong(trackOf(row))

    private fun playlist(id: String) = "/playlists/" + id.encodeURLPathPart()

    /**
     * Complete only when every page came and they hold as many rows as Spotify says there are, before and after.
     * A row that can't be read and isn't one to [leaveOut] makes it uncounted.
     */
    private suspend fun <T : Any> listing(path: String, leaveOut: (JsonObject) -> Boolean = { false }, read: (JsonObject) -> T?): Listing<T> {
        val items = ArrayList<T>()
        val totals = HashSet<Long?>()
        var rows = 0L
        var unreadable = 0
        var next: String? = path
        var pages = 0
        while (next != null && pages++ < MAX_PAGES) {
            val page = parseObject(account.send(HttpMethod.Get, next))
            val entries = page["items"] as? JsonArray ?: throw SpotifyException.UnknownAnswer("a page without a list")
            rows += entries.size
            totals += page.long("total")
            for (entry in entries) {
                val row = entry as? JsonObject
                val item = row?.let(read)
                if (item != null) items += item else if (row == null || !leaveOut(row)) unreadable++
            }
            next = page.text("next")
        }
        return Listing(items, complete = next == null && totals.singleOrNull() == rows, counted = unreadable == 0)
    }

    private companion object {
        const val MAX_PAGES = 400
    }
}
