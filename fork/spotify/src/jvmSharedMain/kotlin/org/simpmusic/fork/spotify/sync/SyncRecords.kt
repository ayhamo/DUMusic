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
    val renamedAtMs: Long = 0,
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
