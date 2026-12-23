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
package org.simpmusic.fork.spotify.web

import kotlinx.serialization.json.JsonObject
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.http.long
import org.simpmusic.fork.spotify.http.obj
import org.simpmusic.fork.spotify.http.objects
import org.simpmusic.fork.spotify.http.path
import org.simpmusic.fork.spotify.http.text
import org.simpmusic.fork.spotify.model.SpotifyPlaylist
import org.simpmusic.fork.spotify.model.SpotifySong

/** [rows] counts everything on the page, also what isn't a song or playlist, so the next page starts in the right place. */
internal class WebPage<T>(val items: List<T>, val rows: Int, val total: Int)

internal object WebPlayerAnswers {
    fun playlists(answer: JsonObject): WebPage<SpotifyPlaylist> =
        page(answer.path("data", "me", "libraryV3"), "library") { row ->
            val item = row.obj("item")
            val data = item?.obj("data")?.takeIf { it.text("__typename") == "Playlist" }
            val uri = item?.text("_uri") ?: data?.text("uri")
            val name = data?.text("name")
            if (uri == null || name == null) return@page null
            val owner = data.path("ownerV2", "data")
            SpotifyPlaylist(
                id = uri.substringAfterLast(':'),
                name = name,
                ownerId = owner?.text("uri")?.substringAfterLast(':') ?: owner?.text("id"),
                ownerName = owner?.text("name"),
                imageUrl = data.obj("images")?.objects("items")?.firstOrNull()?.largestImage(),
            )
        }

    fun playlistSongs(answer: JsonObject): WebPage<SpotifySong> =
        page(answer.path("data", "playlistV2", "content"), "playlist") { row -> song(row.path("itemV2", "data"), uri = null) }

    fun likedSongs(answer: JsonObject): WebPage<SpotifySong> =
        page(answer.path("data", "me", "library", "tracks"), "Liked Songs") { row ->
            song(row.path("track", "data"), row.path("track")?.text("_uri"))
        }

    private fun <T : Any> page(list: JsonObject?, what: String, read: (JsonObject) -> T?): WebPage<T> {
        list ?: throw SpotifyException.UnknownAnswer("no $what in it")
        val rows = list.objects("items")
        return WebPage(rows.mapNotNull(read), rows.size, list.long("totalCount")?.toInt() ?: rows.size)
    }

    /** Null for episodes and the user's own files, which have no track address. */
    private fun song(data: JsonObject?, uri: String?): SpotifySong? {
        data ?: return null
        val address = (uri ?: data.text("uri") ?: data.text("_uri"))?.takeIf { it.startsWith("spotify:track:") } ?: return null
        val album = data.obj("albumOfTrack")
        return SpotifySong(
            uri = address,
            title = data.text("name") ?: return null,
            artists = data.obj("artists")?.objects("items").orEmpty().mapNotNull { it.obj("profile")?.text("name") },
            album = album?.text("name"),
            durationMs = (data.obj("trackDuration") ?: data.obj("duration"))?.long("totalMilliseconds") ?: 0,
            imageUrl = album?.obj("coverArt")?.largestImage(),
        )
    }

    /** Spotify lists the sizes in no fixed order. */
    private fun JsonObject.largestImage(): String? = objects("sources").maxByOrNull { it.long("width") ?: 0 }?.text("url")
}
