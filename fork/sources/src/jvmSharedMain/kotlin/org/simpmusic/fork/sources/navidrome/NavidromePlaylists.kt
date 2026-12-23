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
        translated { Listing.whole(api.playlist(playlist.id()).songs.map(items::song), page) }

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
