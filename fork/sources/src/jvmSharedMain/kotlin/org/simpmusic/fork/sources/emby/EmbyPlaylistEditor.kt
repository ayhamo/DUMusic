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
package org.simpmusic.fork.sources.emby

import org.simpmusic.fork.sources.PlaylistEditor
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

internal class EmbyPlaylistEditor(private val owner: EmbySource, private val client: EmbyClient, private val user: String) : PlaylistEditor {
    override suspend fun create(name: String, songs: List<SourceKey>): SourceKey {
        val new = client.create("Playlists", mapOf("Name" to name, "Ids" to songs.ids().joinToString(","), "MediaType" to "Audio", "UserId" to user))
        return SourceKey(owner.info.id, ItemKind.Playlist, new.id)
    }

    /** Emby only takes the whole item back, with everything this app doesn't know about it. */
    override suspend fun rename(playlist: SourceKey, name: String) = throw notSupported("rename a playlist")

    override suspend fun delete(playlist: SourceKey) = client.delete("Items/${playlist.id()}")

    override suspend fun add(playlist: SourceKey, songs: List<SourceKey>) = songs.ids().chunked(AT_ONCE).forEach { some ->
        client.post("Playlists/${playlist.id()}/Items", mapOf("Ids" to some.joinToString(","), "UserId" to user))
    }

    override suspend fun remove(playlist: SourceKey, positions: Set<Int>) = rows(playlist).at(positions).chunked(AT_ONCE).forEach { some ->
        client.delete("Playlists/${playlist.id()}/Items", mapOf("EntryIds" to some.joinToString(",")))
    }

    override suspend fun reorder(playlist: SourceKey, songs: List<SourceKey>) = rows(playlist).movesTo(songs.ids()).forEach { move ->
        client.post("Playlists/${playlist.id()}/Items/${move.id}/Move/${move.index}")
    }

    private suspend fun rows(playlist: SourceKey): List<PlaylistRow> = allRows { page ->
        val answer = client.list("Playlists/${playlist.id()}/Items", mapOf("UserId" to user, "StartIndex" to page.offset, "Limit" to page.limit))
        val rows = answer.items.map { item -> PlaylistRow(item.placeId ?: throw playlistChanged(), item.id.takeIf { item.type == "Audio" }) }
        Listing.of(rows, page, answer.total)
    }

    private fun SourceKey.id() = owner.itemOf(this, ItemKind.Playlist)

    private fun List<SourceKey>.ids() = map { owner.itemOf(it, ItemKind.Song) }

    private companion object {
        /** The ids are in the address, which can't be endless. */
        const val AT_ONCE = 50
    }
}
