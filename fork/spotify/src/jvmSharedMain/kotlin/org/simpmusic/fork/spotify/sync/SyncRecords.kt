/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.sync

import kotlinx.serialization.Serializable

/** What the sync remembers of one list. Its content is the sync's own business: store it as JSON and give it back. */
@Serializable
class ListRecord internal constructor(
    internal val links: List<SongLink> = emptyList(),
    /** Songs Spotify's search didn't have, by video id, with the time it was asked. */
    internal val notOnSpotify: Map<String, Long> = emptyMap(),
    /** The [Removal.id] of each removal that waits for the user's word. */
    internal val held: Set<String> = emptySet(),
) {
    internal fun copy(
        links: List<SongLink> = this.links,
        notOnSpotify: Map<String, Long> = this.notOnSpotify,
        held: Set<String> = this.held,
    ) = ListRecord(links, notOnSpotify, held)

    /** [link] in the place of the one for the same song, or added. */
    internal fun with(link: SongLink): ListRecord {
        val at = links.indexOfFirst { it.uri == link.uri || it.videoId == link.videoId }
        return copy(links = if (at < 0) links + link else links.toMutableList().also { it[at] = link })
    }
}

/** A Spotify playlist and its YouTube Music twin. */
@Serializable
data class PlaylistPair(
    /** Stays the same for the life of the pair. */
    val id: String,
    val name: String,
    /** Null while the playlist still has to be made there. */
    val spotifyId: String?,
    val youtubeId: String?,
    /** When the sync started to make the missing one. */
    val madeAtMs: Long = 0,
    /** Playlists that had this name there before that. They are the user's, not the one the sync made. */
    val sameNameBefore: Set<String> = emptySet(),
    val renamedAtMs: Long = 0,
    /** Since when Spotify's list lacks its playlist; 0 while it is listed. */
    val unlistedSinceMs: Long = 0,
    /** The user deleted one of the two. The other one stays, and no new one is made. */
    val ended: Boolean = false,
)

/** Where the sync keeps its memory. Each save must be written completely or not at all. */
interface SyncStore {
    suspend fun settings(): SyncSettings

    suspend fun save(settings: SyncSettings)

    /** [id] is [LIKED_SONGS] or a [PlaylistPair.id]. */
    suspend fun list(id: String): ListRecord?

    suspend fun save(id: String, record: ListRecord)

    suspend fun pairs(): List<PlaylistPair>

    suspend fun save(pairs: List<PlaylistPair>)

    /** Forgets every list and pair, not the settings. */
    suspend fun forgetLists()

    companion object {
        const val LIKED_SONGS = "liked"
    }
}
