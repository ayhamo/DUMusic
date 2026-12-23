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

    /** Removes the songs at [positions], counted from 0. */
    suspend fun remove(id: String, positions: Collection<Int>) {
        if (positions.isNotEmpty()) update(id, "songIndexToRemove" to positions.distinct())
    }

    /**
     * Puts the same songs in a new order. Subsonic can only replace the whole list, which would undo a
     * change made on another device meanwhile, so the list is read again first and has to hold exactly
     * these songs; else [SubsonicException.PlaylistChanged].
     */
    suspend fun reorder(id: String, songIds: List<String>) {
        val now = playlist(id).songs.map { it.id }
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
