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

import org.simpmusic.fork.sources.Favourites
import org.simpmusic.fork.sources.Genres
import org.simpmusic.fork.sources.LyricsReader
import org.simpmusic.fork.sources.Mixes
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.PlayReports
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.Radio
import org.simpmusic.fork.sources.Ratings
import org.simpmusic.fork.sources.ServerQueue
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.itemOf
import org.simpmusic.fork.sources.library.onceIf
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.AlbumPage
import org.simpmusic.fork.sources.model.ArtistPage
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Lyrics
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.sources.notSupported
import org.simpmusic.fork.sources.plays.QueuedPlays
import org.simpmusic.fork.subsonic.SubsonicClient
import org.simpmusic.fork.subsonic.api.AlbumListType
import org.simpmusic.fork.subsonic.api.StarItem
import org.simpmusic.fork.subsonic.model.SearchResult
import org.simpmusic.fork.subsonic.plays.PlayReportTarget
import java.io.File
import org.simpmusic.fork.subsonic.api.Page as SubsonicPage
import org.simpmusic.fork.subsonic.media.StreamQuality as SubsonicQuality

/** A Navidrome or other Subsonic server, through fork-subsonic. */
internal class NavidromeSource(
    override val info: SourceInfo,
    private val client: SubsonicClient,
    username: String,
    playsFile: File,
) : MusicSource {
    private val items = NavidromeItems(info.id, username)

    override suspend fun check() {
        translated { client.system.checkLogin() }
    }

    override val songOrders = listOf(SongOrder.Unsorted, SongOrder.Random)

    override suspend fun songs(order: SongOrder, page: Page): Listing<SourceSong> = translated {
        val songs = when (order) {
            SongOrder.Unsorted -> client.search.allSongs(page.subsonic())
            SongOrder.Random -> client.browsing.randomSongs(page.limit)
            else -> throw notSupported("order $order")
        }
        Listing.of(songs.map(items::song), page).onceIf(order == SongOrder.Random)
    }

    override val albumOrders = AlbumOrder.entries

    override suspend fun albums(order: AlbumOrder, page: Page): Listing<SourceAlbum> = translated {
        val type = when (order) {
            AlbumOrder.Name -> AlbumListType.ByName
            AlbumOrder.Artist -> AlbumListType.ByArtist
            AlbumOrder.Newest -> AlbumListType.Newest
            AlbumOrder.MostPlayed -> AlbumListType.Frequent
            AlbumOrder.RecentlyPlayed -> AlbumListType.Recent
            AlbumOrder.Random -> AlbumListType.Random
        }
        val asked = page.copy(limit = page.limit.coerceAtMost(MAX_PAGE))
        Listing.of(client.albumLists.albums(type, asked.subsonic()).map(items::album), asked).onceIf(order == AlbumOrder.Random)
    }

    override suspend fun artists(page: Page): Listing<SourceArtist> =
        translated { Listing.whole(client.browsing.artists().map(items::artist), page) }

    override suspend fun song(key: SourceKey): SourceSong =
        translated { items.song(client.browsing.song(itemOf(key, ItemKind.Song))) }

    override suspend fun album(key: SourceKey): AlbumPage = translated {
        val album = client.browsing.album(itemOf(key, ItemKind.Album))
        AlbumPage(items.album(album), album.songs.map(items::song))
    }

    override suspend fun artist(key: SourceKey): ArtistPage = translated {
        val artist = client.browsing.artist(itemOf(key, ItemKind.Artist))
        ArtistPage(items.artist(artist), artist.albums.map(items::album))
    }

    override suspend fun search(query: String, page: Page): SearchHits {
        if (query.isBlank()) return SearchHits() // which would list everything
        return translated { hits(client.search.search(query.trim(), page.subsonic(), page.subsonic(), page.subsonic())) }
    }

    override val convertsStreams get() = true

    override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation {
        val wanted = when (quality) {
            StreamQuality.Original -> SubsonicQuality.Original
            is StreamQuality.Converted -> SubsonicQuality.Converted(quality.format, quality.maxBitRate)
        }
        return location(client.media.stream(itemOf(song, ItemKind.Song), wanted))
    }

    override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation =
        location(client.media.cover(itemOf(cover, ItemKind.Cover), sizePx))

    /** Subsonic has its login in the address, so there are no headers. */
    private fun location(url: String) =
        MediaLocation.Http(client.media.withLogin(url), emptyMap(), checkNotNull(client.media.cacheKey(url)))

    override val genres = object : Genres {
        override suspend fun all(): List<SourceGenre> = translated { client.browsing.genres().map(items::genre) }

        override suspend fun songs(genre: SourceKey, page: Page) = translated {
            val asked = page.copy(limit = page.limit.coerceAtMost(MAX_PAGE))
            Listing.of(client.browsing.songsByGenre(itemOf(genre, ItemKind.Genre), asked.subsonic()).map(items::song), asked)
        }
    }

    override val playlists: Playlists = NavidromePlaylists(this, client.playlists, items)

    override val favourites = object : Favourites {
        override val kinds = setOf(ItemKind.Song, ItemKind.Album, ItemKind.Artist)

        override suspend fun all(): SearchHits = translated { hits(client.annotations.starred()) }

        override suspend fun set(item: SourceKey, favourite: Boolean) {
            if (item.kind !in kinds) throw notSupported("favourite ${item.kind}")
            val id = itemOf(item, item.kind)
            val star = when (item.kind) {
                ItemKind.Album -> StarItem.Album(id)
                ItemKind.Artist -> StarItem.Artist(id)
                else -> StarItem.Song(id)
            }
            translated { if (favourite) client.annotations.star(star) else client.annotations.unstar(star) }
        }
    }

    override val ratings = object : Ratings {
        override suspend fun set(song: SourceKey, stars: Int) = translated { client.annotations.rate(itemOf(song, ItemKind.Song), stars) }
    }

    /** Navidrome knows similar songs from Last.fm and the like, and has none when that is off. */
    override val mixes = object : Mixes {
        override val kinds = setOf(ItemKind.Song, ItemKind.Album, ItemKind.Artist)

        override suspend fun similar(to: SourceKey, count: Int): List<SourceSong> {
            if (to.kind !in kinds) throw notSupported("mix of ${to.kind}")
            return translated { client.discovery.similarSongs(itemOf(to, to.kind), count).map(items::song) }
        }
    }

    override val plays: PlayReports = QueuedPlays(this, playsFile, playTarget(username)) { id ->
        translated { client.annotations.nowPlaying(id) }
    }

    /** Under the source's id, which stays when the server gets another address. */
    private fun playTarget(username: String) = object : PlayReportTarget by client.playReports(username) {
        override val account = info.id
    }

    override val lyrics = object : LyricsReader {
        override suspend fun lyrics(song: SourceKey): Lyrics? = translated {
            client.lyrics.lyrics(itemOf(song, ItemKind.Song)).firstOrNull()?.takeIf { it.lines.isNotEmpty() }?.let(items::lyrics)
        }
    }

    override val radio: Radio = NavidromeRadio(client.radio, items)

    override val queue: ServerQueue = NavidromeQueue(this, client.resume, items)

    override fun close() = client.close()

    private fun hits(found: SearchResult) =
        SearchHits(found.songs.map(items::song), found.albums.map(items::album), found.artists.map(items::artist))

    private fun Page.subsonic() = SubsonicPage(limit, offset)

    private companion object {
        /** More than this a Subsonic server cuts off, which would look like the end of the list. */
        const val MAX_PAGE = 500
    }
}
