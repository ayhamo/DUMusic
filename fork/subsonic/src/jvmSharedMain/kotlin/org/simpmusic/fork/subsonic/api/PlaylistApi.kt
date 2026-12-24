/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.error.SubsonicException
import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.http.params
import org.simpmusic.fork.subsonic.model.Playlist
import org.simpmusic.fork.subsonic.model.PlaylistWithSongs

class PlaylistApi internal constructor(private val transport: Transport) {
    /** The account's own playlists and the public ones of others. */
    suspend fun playlists(): List<Playlist> = transport.call("getPlaylists") { it.playlists?.playlist.orEmpty() }

    suspend fun playlist(id: String): PlaylistWithSongs =
        transport.call("getPlaylist", params("id" to id)) {
            it.playlist ?: throw SubsonicException.NotFound("The server doesn't have that playlist")
        }

    /**
     * A playlist that is about to be changed, or [SubsonicException.PartialPlaylist] when the server left songs
     * out: places in a part of a list are the wrong ones, and putting it back would lose the rest.
     */
    suspend fun whole(id: String): PlaylistWithSongs = playlist(id).also {
        if ((it.songCount ?: 0) > it.songs.size) throw SubsonicException.PartialPlaylist()
    }

    /** The new playlist's id. */
    suspend fun create(name: String, songIds: List<String> = emptyList()): String {
        val id = transport.call("createPlaylist", params("name" to name, "songId" to songIds)) { it.playlist?.id }
        // Before Subsonic 1.14 the answer is empty.
        return id ?: playlists().lastOrNull { it.name == name }?.id
            ?: throw SubsonicException.NotFound("The server didn't keep the new playlist")
    }

    suspend fun delete(id: String) = transport.call("deletePlaylist", params("id" to id)) {}

    /** Changes what isn't null. */
    suspend fun edit(id: String, name: String? = null, comment: String? = null, public: Boolean? = null) =
        update(id, "name" to name, "comment" to comment, "public" to public)

    /** Adds songs at the end, a part at a time, so a long list doesn't become one huge request. */
    suspend fun add(id: String, songIds: List<String>) =
        songIds.chunked(SONGS_PER_REQUEST).forEach { update(id, "songIdToAdd" to it) }

    /** Removes the songs at [positions], counted from 0 in the [whole] list. */
    suspend fun remove(id: String, positions: Collection<Int>) {
        if (positions.isNotEmpty()) update(id, "songIndexToRemove" to positions.distinct())
    }

    /**
     * Puts the same songs in a new order. Subsonic can only replace the whole list, which would undo a
     * change made on another device meanwhile, so the list is read again first and has to hold exactly
     * these songs; else [SubsonicException.PlaylistChanged], or what [whole] throws.
     */
    suspend fun reorder(id: String, songIds: List<String>) {
        val now = whole(id).songs.map { it.id }
        if (now == songIds) return
        if (now.sorted() != songIds.sorted()) throw SubsonicException.PlaylistChanged()
        transport.call("createPlaylist", params("playlistId" to id, "songId" to songIds)) {}
    }

    private suspend fun update(id: String, vararg changes: Pair<String, Any?>) =
        transport.call("updatePlaylist", params("playlistId" to id, *changes)) {}

    private companion object {
        const val SONGS_PER_REQUEST = 200
    }
}
