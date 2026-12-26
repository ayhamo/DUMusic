/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.links

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import org.simpmusic.fork.spotify.model.SpotifySong

/** What a public page says. Of an artist, [songs] are some of the best known. */
internal class LinkedPage(
    val name: String,
    val artists: List<String>,
    val songs: List<SpotifySong>,
    /** False when the page shows only the beginning of its list. */
    val complete: Boolean = true,
)

/** Spotify's page for embedding, which needs no sign-in. Null when Spotify doesn't have it, or not for everyone. */
internal fun readSpotifyPage(html: String): LinkedPage? {
    val page = parse(script(html, "__NEXT_DATA__"))["props"]["pageProps"]
    if (page["status"].number == 404L) return null
    val entity = page["state"]["data"]["entity"]
    val name = checkNotNull(entity["title"].text ?: entity["name"].text) { "An unknown Spotify page" }
    if (entity["type"].text == "track") {
        val artists = entity["artists"].items.mapNotNull { it["name"].text }
        return LinkedPage(name, artists, listOf(entity.spotifySong(name, artists)))
    }
    val rows = entity["trackList"].items
    val songs = rows.filter { it["uri"].text?.startsWith("spotify:track:") == true }.mapNotNull { row ->
        row["title"].text?.let { row.spotifySong(it, names(row["subtitle"].text)) }
    }
    val artists = if (entity["type"].text == "artist") listOf(name) else names(entity["subtitle"].text)
    return LinkedPage(name, artists, songs, complete = rows.size < SPOTIFY_SHOWS)
}

private fun JsonElement?.spotifySong(title: String, artists: List<String>) = SpotifySong(
    uri = this["uri"].text.orEmpty(),
    title = title,
    artists = artists,
    durationMs = this["duration"].number ?: 0,
    explicit = this["isExplicit"].isTrue,
)

/** Spotify puts a no-break space after the comma between two artists, but not into "Tyler, The Creator". */
private fun names(subtitle: String?): List<String> = subtitle.orEmpty().split(",\u00a0").map { it.trim() }.filter { it.isNotEmpty() }

/** The answer of Apple's public lookup: the album or artist first, then songs; or just the song. Null when it knows none. */
internal fun readAppleLookup(answer: String): LinkedPage? {
    val rows = parse(answer)["results"].items
    val first = rows.firstOrNull() ?: return null
    val artists = listOfNotNull(first["artistName"].text)
    val name = when (first["wrapperType"].text) {
        "artist" -> first["artistName"].text
        "collection" -> first["collectionName"].text
        else -> first["trackName"].text
    }
    val songs = rows.filter { it["kind"].text == "song" }.mapNotNull { row ->
        row["trackName"].text?.let { title ->
            SpotifySong(
                uri = "apple:${row["trackId"].text}",
                title = title,
                artists = listOfNotNull(row["artistName"].text),
                album = row["collectionName"].text,
                durationMs = row["trackTimeMillis"].number ?: 0,
                explicit = row["trackExplicitness"].text == "explicit",
                imageUrl = row["artworkUrl100"].text?.replace("100x100", "300x300"),
            )
        }
    }
    return LinkedPage(checkNotNull(name) { "An unknown lookup answer" }, artists, songs)
}

/** A playlist on Apple Music's website, which the lookup doesn't know. */
internal fun readApplePlaylist(html: String): LinkedPage {
    val sections = parse(script(html, "serialized-server-data"))["data"].items.firstOrNull()["data"]["sections"].items
    val about = runCatching { parse(script(html, "schema:music-playlist")) }.getOrNull()
    val header = sections.firstOrNull { it["itemKind"].text == "containerDetailHeaderLockup" }["items"].items.firstOrNull()
    val songs = sections.filter { it["itemKind"].text == "trackLockup" }.flatMap { it["items"].items }.mapNotNull { row ->
        row["title"].text?.let { title ->
            SpotifySong(
                uri = "apple:${row["contentDescriptor"]["identifiers"]["storeAdamID"].text}",
                title = title,
                artists = row["subtitleLinks"].items.mapNotNull { it["title"].text }.ifEmpty { listOfNotNull(row["artistName"].text) },
                album = row["tertiaryLinks"].items.firstOrNull()["title"].text,
                durationMs = row["duration"].number ?: 0,
                explicit = row["showExplicitBadge"].isTrue,
                imageUrl = row["artwork"]["dictionary"]["url"].text?.replace("{w}x{h}", "300x300")?.replace("{f}", "jpg"),
            )
        }
    }
    val name = checkNotNull(header["title"].text ?: about["name"].text) { "An unknown Apple Music page" }
    return LinkedPage(name, emptyList(), songs, complete = songs.size >= (about["numTracks"].number ?: 0))
}

/** What is inside the script element with this id. */
private fun script(html: String, id: String): String {
    val start = Regex("<script[^>]*\\bid=\"?${Regex.escape(id)}\"?[^>]*>").find(html)
    return html.substring(checkNotNull(start) { "The page has no $id" }.range.last + 1).substringBefore("</script>")
}

private fun parse(json: String): JsonElement = Json.parseToJsonElement(json)

private operator fun JsonElement?.get(name: String): JsonElement? = (this as? JsonObject)?.get(name)

private val JsonElement?.items: List<JsonElement> get() = (this as? JsonArray).orEmpty()
private val JsonElement?.text: String? get() = (this as? JsonPrimitive)?.contentOrNull?.ifBlank { null }
private val JsonElement?.number: Long? get() = (this as? JsonPrimitive)?.longOrNull
private val JsonElement?.isTrue: Boolean get() = text == "true"

/** A longer list is cut here, without a word about it. */
private const val SPOTIFY_SHOWS = 100
