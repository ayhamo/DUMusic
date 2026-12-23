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
package org.simpmusic.fork.spotify.sync

import org.simpmusic.fork.spotify.match.youtubeSong
import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.model.YouTubeSong
import java.io.IOException

/** A YouTube Music account in memory, which can list late, list partly, and fail. */
class TestYouTubeAccount : YouTubeAccount {
    class Playlist(var name: String, val songs: MutableList<String> = ArrayList())

    val catalogue = LinkedHashMap<String, YouTubeSong>()

    /** Newest first. */
    val liked = ArrayList<String>()
    val playlists = LinkedHashMap<String, Playlist>()
    val changes = ArrayList<String>()

    var signedInAs: String? = "channel"
    var complete = true

    /** The header's count of songs is the number of rows. */
    var counted = true

    /** Songs it never takes. */
    var refused = emptySet<String>()

    /** Called after each change. */
    var afterChange: () -> Unit = {}

    /** What the lists show instead of the truth. */
    var likedShown: List<String>? = null
    var playlistsShown: Set<String>? = null

    /** Thrown before the next change is made, or right after it. */
    var failBefore: Throwable? = null
    var failAfter: Throwable? = null

    fun song(id: String, title: String, artist: String = "Artist", seconds: Int = 200) {
        catalogue[id] = youtubeSong(id, title, artist, seconds)
    }

    private fun change(what: String, make: () -> Unit) {
        failBefore?.let { failBefore = null; throw it }
        make()
        changes += what
        afterChange()
        failAfter?.let { failAfter = null; throw it }
    }

    override suspend fun channel() = signedInAs

    override suspend fun likedSongs() = Listing((likedShown ?: liked).map(catalogue::getValue), complete, counted)

    override suspend fun like(videoIds: List<String>) = change("like $videoIds") {
        if (videoIds.any { it in refused }) throw IOException("refused")
        videoIds.forEach { liked.add(0, it) }
    }

    override suspend fun unlike(videoIds: List<String>) = change("unlike $videoIds") { liked -= videoIds.toSet() }

    override suspend fun playlists() =
        Listing(playlists.filterKeys { playlistsShown?.contains(it) ?: true }.map { (id, it) -> YouTubePlaylist(id, it.name) }, complete)

    override suspend fun playlistSongs(id: String) = playlists[id]?.let { Listing(it.songs.map(catalogue::getValue), complete, counted) }

    override suspend fun createPlaylist(name: String): String {
        val id = "yt${playlists.size + 1}"
        change("create $name") { playlists[id] = Playlist(name) }
        return id
    }

    override suspend fun renamePlaylist(id: String, name: String) = change("rename $id $name") { playlists.getValue(id).name = name }

    override suspend fun addToPlaylist(id: String, videoIds: List<String>) =
        change("add $id $videoIds") { playlists.getValue(id).songs += videoIds }

    override suspend fun removeFromPlaylist(id: String, videoIds: List<String>) =
        change("remove $id $videoIds") { playlists.getValue(id).songs -= videoIds.toSet() }
}
