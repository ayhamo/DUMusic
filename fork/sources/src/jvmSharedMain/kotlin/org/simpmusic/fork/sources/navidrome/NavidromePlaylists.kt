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
package org.simpmusic.fork.sources.navidrome

import org.simpmusic.fork.sources.PlaylistEditor
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.itemOf
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.subsonic.api.PlaylistApi

internal class NavidromePlaylists(
    private val navidrome: NavidromeSource,
    private val api: PlaylistApi,
    private val items: NavidromeItems,
) : Playlists {
    override suspend fun all(): List<SourcePlaylist> = translated { api.playlists().map(items::playlist) }

    override suspend fun songs(playlist: SourceKey, page: Page): Listing<SourceSong> =
        translated {
            val found = api.playlist(playlist.id())
            Listing.whole(found.songs.map(items::song), page).copy(total = maxOf(found.songs.size, found.songCount ?: 0))
        }

    override val editor = object : PlaylistEditor {
        override suspend fun create(name: String, songs: List<SourceKey>): SourceKey =
            translated { items.key(ItemKind.Playlist, api.create(name, songs.ids())) }

        override suspend fun rename(playlist: SourceKey, name: String) = translated { api.edit(playlist.id(), name = name) }

        override suspend fun delete(playlist: SourceKey) = translated { api.delete(playlist.id()) }

        override suspend fun add(playlist: SourceKey, songs: List<SourceKey>) = translated { api.add(playlist.id(), songs.ids()) }

        override suspend fun remove(playlist: SourceKey, positions: Set<Int>) = translated { api.remove(playlist.id(), positions) }

        override suspend fun reorder(playlist: SourceKey, songs: List<SourceKey>) =
            translated { api.reorder(playlist.id(), songs.ids()) }
    }

    private fun SourceKey.id() = navidrome.itemOf(this, ItemKind.Playlist)

    private fun List<SourceKey>.ids() = map { navidrome.itemOf(it, ItemKind.Song) }
}
