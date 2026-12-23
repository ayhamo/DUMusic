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
package org.simpmusic.fork.sources.plex

import org.simpmusic.fork.sources.PlaylistEditor
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.itemOf
import org.simpmusic.fork.sources.library.PlaylistRow
import org.simpmusic.fork.sources.library.allRows
import org.simpmusic.fork.sources.library.at
import org.simpmusic.fork.sources.library.movesTo
import org.simpmusic.fork.sources.library.playlistChanged
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.notSupported

internal class PlexPlaylistEditor(private val owner: PlexSource, private val client: PlexClient) : PlaylistEditor {
    override suspend fun create(name: String, songs: List<SourceKey>): SourceKey {
        val some = songs.ids().chunked(AT_ONCE)
        if (some.isEmpty()) throw notSupported("an empty playlist")
        val params = mapOf("type" to "audio", "title" to name, "smart" to 0, "uri" to address(some.first()))
        val new = client.post("/playlists", params).items.firstOrNull()
            ?: throw SourceException(Problem.Server, "The server didn't keep the new playlist")
        some.drop(1).forEach { add(new.ratingKey, it) }
        return SourceKey(owner.info.id, ItemKind.Playlist, new.ratingKey)
    }

    override suspend fun rename(playlist: SourceKey, name: String) = client.put("/playlists/${playlist.id()}", mapOf("title" to name))

    override suspend fun delete(playlist: SourceKey) = client.delete("/playlists/${playlist.id()}")

    override suspend fun add(playlist: SourceKey, songs: List<SourceKey>) = songs.ids().chunked(AT_ONCE).forEach { add(playlist.id(), it) }

    override suspend fun remove(playlist: SourceKey, positions: Set<Int>) =
        rows(playlist).at(positions).forEach { client.delete("/playlists/${playlist.id()}/items/$it") }

    override suspend fun reorder(playlist: SourceKey, songs: List<SourceKey>) = rows(playlist).movesTo(songs.ids()).forEach { move ->
        client.put("/playlists/${playlist.id()}/items/${move.id}/move", mapOf("after" to move.after))
    }

    private suspend fun add(playlist: String, songs: List<String>) = client.put("/playlists/$playlist/items", mapOf("uri" to address(songs)))

    /** Songs the way Plex wants them named for a playlist. */
    private suspend fun address(songs: List<String>): String {
        val server = client.get("/identity").machineIdentifier ?: throw SourceException(Problem.Server, "The server didn't say who it is")
        return "server://$server/${PlexSource.LIBRARY}/library/metadata/${songs.joinToString(",")}"
    }

    private suspend fun rows(playlist: SourceKey): List<PlaylistRow> = allRows { page ->
        val answer = client.get("/playlists/${playlist.id()}/items", with(owner) { page.params() })
        val rows = answer.items.map { PlaylistRow(it.playlistItemID ?: throw playlistChanged(), it.ratingKey) }
        Listing.of(rows, page, answer.totalSize)
    }

    private fun SourceKey.id() = owner.itemOf(this, ItemKind.Playlist)

    private fun List<SourceKey>.ids() = map { owner.itemOf(it, ItemKind.Song) }

    private companion object {
        /** The ids are in the address, which can't be endless. */
        const val AT_ONCE = 100
    }
}
