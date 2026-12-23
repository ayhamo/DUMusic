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
