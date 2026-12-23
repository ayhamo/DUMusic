/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.web

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** The web player's queries, which Spotify knows by the hash of their text. A changed hash stops the query working. */
internal enum class StoredQuery(val operation: String, val hash: String) {
    Library("libraryV3", "973e511ca44261fda7eebac8b653155e7caee3675abb4fb110cc1b8c78b091c3"),
    Playlist("fetchPlaylist", "346811f856fb0b7e4f6c59f8ebea78dd081c6e2fb01b77c954b26259d5fc6763"),
    LikedSongs("fetchLibraryTracks", "087278b20b743578a6262c2b0b4bcd20d879c503cc359a2285baf083ef944240"),
}

internal fun libraryPage(offset: Int): JsonObject = buildJsonObject {
    put("filters", texts("Playlists"))
    put("order", JsonNull)
    put("textFilter", "")
    put("features", texts("LIKED_SONGS", "YOUR_EPISODES_V2", "PRERELEASES", "EVENTS"))
    put("limit", 50)
    put("offset", offset)
    put("flatten", true) // playlists inside folders too
    put("expandedFolders", texts())
    put("folderUri", JsonNull)
    put("includeFoldersWhenFlattening", false)
}

internal fun playlistPage(id: String, offset: Int): JsonObject = buildJsonObject {
    put("uri", "spotify:playlist:$id")
    put("offset", offset)
    put("limit", 100)
    put("enableWatchFeedEntrypoint", false)
}

internal fun likedSongsPage(offset: Int): JsonObject = buildJsonObject {
    put("offset", offset)
    put("limit", 100)
}

private fun texts(vararg values: String) = JsonArray(values.map(::JsonPrimitive))
