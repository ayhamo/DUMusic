/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

    /** Its lists can be read, but it takes no likes. */
    var away = false

    /** Called before the likes are listed. */
    var beforeLikes: suspend () -> Unit = {}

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

    override suspend fun likedSongs(): Listing<YouTubeSong> {
        beforeLikes()
        return Listing((likedShown ?: liked).map(catalogue::getValue), complete, counted)
    }

    /** One by one, as the real one: [before] each, and what was liked before one fails stays liked. */
    override suspend fun like(videoIds: List<String>, before: suspend () -> Unit) {
        failBefore?.let { failBefore = null; throw it }
        videoIds.forEach {
            before()
            if (it in refused) throw SongRefused()
            if (away) throw IOException("offline")
            liked.add(0, it)
            afterChange()
        }
        changes += "like $videoIds"
        failAfter?.let { failAfter = null; throw it }
    }

    override suspend fun unlike(videoIds: List<String>, before: suspend () -> Unit) = change("unlike $videoIds") { liked -= videoIds.toSet() }

    override suspend fun playlists() =
        Listing(playlists.filterKeys { playlistsShown?.contains(it) ?: true }.map { (id, it) -> YouTubePlaylist(id, it.name) }, complete)

    override suspend fun playlistSongs(id: String) = playlists[id]?.let { Listing(it.songs.map(catalogue::getValue), complete, counted) }

    override suspend fun createPlaylist(name: String): String {
        val id = "yt${playlists.size + 1}"
        change("create $name") { playlists[id] = Playlist(name) }
        return id
    }

    override suspend fun renamePlaylist(id: String, name: String) = change("rename $id $name") { playlists.getValue(id).name = name }

    override suspend fun addToPlaylist(id: String, videoIds: List<String>, before: suspend () -> Unit) =
        change("add $id $videoIds") { playlists.getValue(id).songs += videoIds }

    override suspend fun removeFromPlaylist(id: String, videoIds: List<String>, before: suspend () -> Unit) =
        change("remove $id $videoIds") { playlists.getValue(id).songs -= videoIds.toSet() }
}
