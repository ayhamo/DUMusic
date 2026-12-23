/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.http.params
import org.simpmusic.fork.subsonic.model.Bookmark
import org.simpmusic.fork.subsonic.model.PlayQueue

/** Places to come back to: the account's saved queue and its bookmarks. */
class ResumeApi internal constructor(private val transport: Transport) {
    /** Null when none is saved. */
    suspend fun playQueue(): PlayQueue? =
        transport.call("getPlayQueue") { answer -> answer.playQueue?.takeIf { it.songs.isNotEmpty() } }

    /** [currentId] has to be one of [songIds]. An empty list clears the saved queue on OpenSubsonic servers. */
    suspend fun savePlayQueue(songIds: List<String>, currentId: String? = songIds.firstOrNull(), positionMs: Long = 0) {
        require(songIds.isEmpty() || currentId in songIds) { "The current song isn't in the queue" }
        val place = if (songIds.isEmpty()) emptyList() else params("current" to currentId, "position" to positionMs)
        transport.call("savePlayQueue", params("id" to songIds) + place) {}
    }

    suspend fun bookmarks(): List<Bookmark> = transport.call("getBookmarks") { it.bookmarks?.bookmark.orEmpty() }

    /** Replaces the song's bookmark when it has one. */
    suspend fun setBookmark(songId: String, positionMs: Long, comment: String? = null) =
        transport.call("createBookmark", params("id" to songId, "position" to positionMs, "comment" to comment)) {}

    suspend fun deleteBookmark(songId: String) = transport.call("deleteBookmark", params("id" to songId)) {}
}
