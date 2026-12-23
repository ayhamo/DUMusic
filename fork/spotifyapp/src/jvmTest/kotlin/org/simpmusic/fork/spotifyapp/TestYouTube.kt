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

import com.maxrave.kotlinytmusicscraper.models.response.BrowseResponse
import kotlinx.serialization.json.Json
import org.simpmusic.fork.spotifyapp.youtube.YouTubeCalls

/** A YouTube Music account that answers with pages in the shape YouTube Music sends them. */
class TestYouTube : YouTubeCalls {
    class Playlist(var name: String, val videoIds: MutableList<String> = ArrayList(), val own: Boolean = true)

    /** Video id to title. */
    val titles = HashMap<String, String>()

    /** Newest first. */
    val liked = ArrayList<String>()
    val playlists = LinkedHashMap<String, Playlist>()
    val changes = ArrayList<String>()

    var pageSize = 100

    /** The most liked songs it shows, as the real one does. */
    var mostLiked = 5_000

    /** Called before a page is given out; may throw. */
    var beforePage: (name: String, from: Int) -> Unit = { _, _ -> }

    /** Replaces a row's JSON. */
    var row: (videoId: String) -> String? = { null }

    /** Below the songs of a playlist: a token that leads to suggestions. */
    var suggestions = false

    /** The count in a playlist's header, when it isn't the number of its rows. */
    var countShown: Int? = null

    fun song(id: String, title: String) = id.also { titles[it] = title }

    override suspend fun page(browseId: String): BrowseResponse = read(
        when {
            browseId == "VLLM" -> songs("VLLM", liked.take(mostLiked), own = false)
            browseId == "FEmusic_liked_playlists" -> library(0)
            else -> playlists[browseId.removePrefix("VL")]?.let { songs(browseId, it.videoIds, it.own) } ?: error("no such playlist")
        },
    )

    override suspend fun nextPage(token: String): BrowseResponse {
        val (name, from) = token.split('@')
        if (name == "library") return read(library(from.toInt()))
        val ids = if (name == "VLLM") liked.take(mostLiked) else playlists.getValue(name.removePrefix("VL")).videoIds
        beforePage(name, from.toInt())
        return read("""{"onResponseReceivedActions":[{"appendContinuationItemsAction":{"targetId":"t","continuationItems":[${rows(name, ids, from.toInt())}]}}]""")
    }

    override suspend fun like(videoId: String) = change("like $videoId") { liked.add(0, videoId) }

    override suspend fun unlike(videoId: String) = change("unlike $videoId") { liked -= videoId }

    override suspend fun create(name: String): String {
        val id = "PL${playlists.size + 1}"
        change("create $name") { playlists[id] = Playlist(name) }
        return id
    }

    override suspend fun rename(playlistId: String, name: String) = change("rename $playlistId") { playlists.getValue(playlistId).name = name }

    override suspend fun add(playlistId: String, videoId: String) = change("add $playlistId $videoId") { playlists.getValue(playlistId).videoIds += videoId }

    override suspend fun remove(playlistId: String, videoId: String, setVideoId: String) =
        change("remove $playlistId $videoId $setVideoId") { playlists.getValue(playlistId).videoIds -= videoId }

    private fun change(what: String, make: () -> Unit) {
        make()
        changes += what
    }

    private fun songs(name: String, ids: List<String>, own: Boolean): String {
        beforePage(name, 0)
        val more = if (suggestions) ""","continuations":[{"nextContinuationData":{"continuation":"suggestions@0"}}]""" else ""
        val editable = """{"musicEditablePlaylistDetailHeaderRenderer":{"header":{"musicResponsiveHeaderRenderer":${count(ids)}}}}"""
        val header = if (own) editable else """{"musicResponsiveHeaderRenderer":${count(ids)}}"""
        val shelf = if (ids.isEmpty()) "" else """{"musicPlaylistShelfRenderer":{"collapsedItemCount":1,"contents":[${rows(name, ids, 0)}]}}"""
        return """{"contents":{"twoColumnBrowseResultsRenderer":{
            "tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[$header]}}}}],
            "secondaryContents":{"sectionListRenderer":{"contents":[$shelf]$more}}}}"""
    }

    private fun count(ids: List<String>) = """{"secondSubtitle":{"runs":[{"text":"${countShown ?: ids.size} Titel"},{"text":" • "},{"text":"6 Stunden"}]}}"""

    private fun rows(name: String, ids: List<String>, from: Int): String {
        val to = minOf(from + pageSize, ids.size)
        val rows = (from until to).map { row(ids[it]) ?: json(ids[it], "$name-$it") }
        val next = """{"continuationItemRenderer":{"continuationEndpoint":{"continuationCommand":{"token":"$name@$to"}}}}"""
        return (if (to < ids.size) rows + next else rows).joinToString(",")
    }

    private fun json(id: String, setVideoId: String) = """{"musicResponsiveListItemRenderer":{
        "playlistItemData":{"playlistSetVideoId":"$setVideoId","videoId":"$id"},
        "flexColumns":[${column(titles.getValue(id), """{"watchEndpoint":{"videoId":"$id"}}""")},
            ${column("Artist", """{"browseEndpoint":{"browseId":"UC1","browseEndpointContextSupportedConfigs":{"browseEndpointContextMusicConfig":{"pageType":"MUSIC_PAGE_TYPE_ARTIST"}}}}""")}],
        "fixedColumns":[{"musicResponsiveListItemFixedColumnRenderer":{"text":{"runs":[{"text":"3:20"}]}}}]}}"""

    private fun column(text: String, endpoint: String) =
        """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"$text","navigationEndpoint":$endpoint}]}}}"""

    private fun library(from: Int): String {
        val all = listOf("LM" to "Liked Music", "SE" to "Episodes for Later") + playlists.map { (id, it) -> id to it.name }
        val to = minOf(from + 25, all.size)
        val cards = all.subList(from, to).map { (id, name) -> card(name, """{"browseEndpoint":{"browseId":"VL$id"}}""") }
        val items = (if (from == 0) listOf(card("New playlist", "{}")) + cards else cards).joinToString(",")
        val more = if (to < all.size) ""","continuations":[{"nextContinuationData":{"continuation":"library@$to"}}]""" else ""
        return if (from > 0) {
            """{"continuationContents":{"gridContinuation":{"items":[$items]$more}}"""
        } else {
            """{"contents":{"singleColumnBrowseResultsRenderer":{"tabs":[{"tabRenderer":{"content":{"sectionListRenderer":{"contents":[{"gridRenderer":{"items":[$items]$more}}]}}}}]}}"""
        }
    }

    private fun card(name: String, endpoint: String) =
        """{"musicTwoRowItemRenderer":{"title":{"runs":[{"text":"$name"}]},"thumbnailRenderer":{},"navigationEndpoint":$endpoint}}"""

    /** [open] is a page without its last bracket. */
    private fun read(open: String): BrowseResponse = Reader.decodeFromString(BrowseResponse.serializer(), "$open,\"responseContext\":{}}")

    private companion object {
        val Reader = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}
