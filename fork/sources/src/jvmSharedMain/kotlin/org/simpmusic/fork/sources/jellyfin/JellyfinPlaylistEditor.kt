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
package org.simpmusic.fork.sources.jellyfin

import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CreatePlaylistDto
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.UpdatePlaylistDto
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
import java.util.UUID

internal class JellyfinPlaylistEditor(
    private val owner: JellyfinSource,
    private val client: ApiClient,
    private val user: UUID,
) : PlaylistEditor {
    override suspend fun create(name: String, songs: List<SourceKey>): SourceKey {
        val new = CreatePlaylistDto(name = name, ids = songs.ids(), userId = user, mediaType = MediaType.AUDIO, users = emptyList(), isPublic = false)
        val id = translated { client.playlistApi.createPlaylist(new) }.content.id
        return SourceKey(owner.info.id, ItemKind.Playlist, id.toString())
    }

    override suspend fun rename(playlist: SourceKey, name: String) {
        translated { client.playlistApi.updatePlaylist(playlist.id(), UpdatePlaylistDto(name = name)) }
    }

    override suspend fun delete(playlist: SourceKey) {
        translated { client.libraryApi.deleteItem(playlist.id()) }
    }

    override suspend fun add(playlist: SourceKey, songs: List<SourceKey>) = songs.ids().chunked(AT_ONCE).forEach { some ->
        translated { client.playlistApi.addItemToPlaylist(playlistId = playlist.id(), ids = some, userId = user) }
    }

    override suspend fun remove(playlist: SourceKey, positions: Set<Int>) = rows(playlist).at(positions).chunked(AT_ONCE).forEach { some ->
        translated { client.playlistApi.removeItemFromPlaylist(playlist.id().toString(), some) }
    }

    override suspend fun reorder(playlist: SourceKey, songs: List<SourceKey>) =
        rows(playlist).movesTo(songs.ids().map { it.toString() }).forEach { move ->
            translated { client.playlistApi.moveItem(playlist.id().toString(), move.id, move.index) }
        }

    private suspend fun rows(playlist: SourceKey): List<PlaylistRow> = allRows { page ->
        val answer = translated { client.playlistApi.getPlaylistItems(playlist.id(), user, page.offset, page.limit) }.content
        val rows = answer.items.map {
            PlaylistRow(it.playlistItemId ?: throw playlistChanged(), it.id.toString().takeIf { _ -> it.type == BaseItemKind.AUDIO })
        }
        Listing.of(rows, page, answer.totalRecordCount)
    }

    private fun SourceKey.id() = owner.uuid(owner.itemOf(this, ItemKind.Playlist))

    private fun List<SourceKey>.ids() = map { owner.uuid(owner.itemOf(it, ItemKind.Song)) }

    private companion object {
        /** The ids are in the address, which can't be endless. */
        const val AT_ONCE = 50
    }
}
