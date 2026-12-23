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
import org.simpmusic.fork.subsonic.model.SearchResult

/** What a listener leaves behind on the server: stars, ratings and plays. */
class AnnotationApi internal constructor(private val transport: Transport) {
    suspend fun starred(): SearchResult = transport.call("getStarred2") { it.starred2 ?: SearchResult() }

    suspend fun star(item: StarItem) = transport.call("star", params(item.parameter to item.id)) {}

    suspend fun unstar(item: StarItem) = transport.call("unstar", params(item.parameter to item.id)) {}

    /** [rating] from 1 to 5; 0 takes it away. [id] is a song's, album's or artist's. */
    suspend fun rate(id: String, rating: Int) {
        require(rating in 0..5) { "A rating is 0 to 5" }
        transport.call("setRating", params("id" to id, "rating" to rating)) {}
    }

    /** Shows a song as playing now. */
    suspend fun nowPlaying(songId: String) =
        transport.call("scrobble", params("id" to songId, "submission" to false)) {}

    /** Counts a finished play. [org.simpmusic.fork.subsonic.plays.PlayReportQueue] does this without losing any offline. */
    suspend fun played(songId: String, startedAtMs: Long) =
        transport.call("scrobble", params("id" to songId, "time" to startedAtMs, "submission" to true)) {}
}

sealed class StarItem(internal val parameter: String) {
    abstract val id: String

    data class Song(override val id: String) : StarItem("id")

    data class Album(override val id: String) : StarItem("albumId")

    data class Artist(override val id: String) : StarItem("artistId")
}
