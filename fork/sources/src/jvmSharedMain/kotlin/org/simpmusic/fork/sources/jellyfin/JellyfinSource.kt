/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.jellyfin

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.artistApi
import org.jellyfin.sdk.api.client.extensions.genreApi
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.instantMixApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.lyricApi
import org.jellyfin.sdk.api.client.extensions.playlistApi
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.api.client.extensions.userDataApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetAlbumArtistsRequest
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.simpmusic.fork.sources.Favourites
import org.simpmusic.fork.sources.Genres
import org.simpmusic.fork.sources.LyricsReader
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.PlayReports
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.Mixes
import org.simpmusic.fork.sources.SourceException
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
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.sources.model.everything
import org.simpmusic.fork.sources.notFound
import org.simpmusic.fork.sources.notSupported
import org.simpmusic.fork.sources.plays.PlayTarget
import org.simpmusic.fork.sources.plays.QueuedPlays
import java.io.File
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

internal class JellyfinSource(
    override val info: SourceInfo,
    private val client: ApiClient,
    userId: String,
    playsFile: File,
) : MusicSource {
    private val user = uuid(userId)
    private val items = JellyfinItems(info.id)
    private val songs = GetItemsRequest(
        userId = user,
        recursive = true,
        includeItemTypes = listOf(BaseItemKind.AUDIO),
        fields = listOf(ItemFields.MEDIA_SOURCES, ItemFields.GENRES, ItemFields.DATE_CREATED),
    )
    private val albums = GetItemsRequest(
        userId = user,
        recursive = true,
        includeItemTypes = listOf(BaseItemKind.MUSIC_ALBUM),
        fields = listOf(ItemFields.DATE_CREATED, ItemFields.CHILD_COUNT),
    )

    override suspend fun check() {
        translated { client.userApi.getCurrentUser() }
    }

    override val songOrders = SongOrder.entries - SongOrder.Unsorted

    override suspend fun songs(order: SongOrder, page: Page): Listing<SourceSong> {
        val sorted = when (order) {
            SongOrder.Name -> songs.by(ItemSortBy.SORT_NAME)
            SongOrder.Newest -> songs.by(ItemSortBy.DATE_CREATED, down = true)
            SongOrder.MostPlayed -> songs.by(ItemSortBy.PLAY_COUNT, down = true)
            SongOrder.RecentlyPlayed -> songs.by(ItemSortBy.DATE_PLAYED, down = true)
            SongOrder.Random -> songs.by(ItemSortBy.RANDOM)
            SongOrder.Unsorted -> throw notSupported("order $order")
        }
        return list(sorted, page, items::song).onceIf(order == SongOrder.Random)
    }

    /** Jellyfin counts plays of songs, not of albums. */
    override val albumOrders = listOf(AlbumOrder.Name, AlbumOrder.Artist, AlbumOrder.Newest, AlbumOrder.Random)

    override suspend fun albums(order: AlbumOrder, page: Page): Listing<SourceAlbum> {
        val sorted = when (order) {
            AlbumOrder.Name -> albums.by(ItemSortBy.SORT_NAME)
            AlbumOrder.Artist -> albums.by(ItemSortBy.ALBUM_ARTIST, ItemSortBy.SORT_NAME)
            AlbumOrder.Newest -> albums.by(ItemSortBy.DATE_CREATED, down = true)
            AlbumOrder.Random -> albums.by(ItemSortBy.RANDOM)
            else -> throw notSupported("order $order")
        }
        return list(sorted, page, items::album).onceIf(order == AlbumOrder.Random)
    }

    override suspend fun artists(page: Page): Listing<SourceArtist> = artists(page, GetAlbumArtistsRequest())

    @Suppress("DEPRECATION") // Marked as going away one day, but the one call for album artists that Jellyfin 12 has.
    private suspend fun artists(page: Page, request: GetAlbumArtistsRequest): Listing<SourceArtist> = translated {
        val asked = request.copy(userId = user, startIndex = page.offset, limit = page.limit, sortBy = listOf(ItemSortBy.SORT_NAME))
        client.artistApi.getAlbumArtists(asked).content.listing(page, items::artist)
    }

    override suspend fun song(key: SourceKey): SourceSong = items.song(item(key, ItemKind.Song))

    override suspend fun album(key: SourceKey): AlbumPage {
        val album = item(key, ItemKind.Album)
        val order = songs.by(ItemSortBy.PARENT_INDEX_NUMBER, ItemSortBy.INDEX_NUMBER, ItemSortBy.SORT_NAME)
        val songs = everything { page -> list(order.copy(albumIds = listOf(album.id)), page, items::song) }
        return AlbumPage(items.album(album), songs)
    }

    override suspend fun artist(key: SourceKey): ArtistPage {
        val artist = item(key, ItemKind.Artist)
        val newest = albums.by(ItemSortBy.PRODUCTION_YEAR, ItemSortBy.SORT_NAME, down = true)
        return ArtistPage(items.artist(artist), everything { page -> list(newest.copy(albumArtistIds = listOf(artist.id)), page, items::album) })
    }

    override suspend fun search(query: String, page: Page): SearchHits {
        val words = query.trim()
        if (words.isEmpty()) return SearchHits()
        return coroutineScope {
            val foundSongs = async { list(songs.copy(searchTerm = words), page, items::song).items }
            val foundAlbums = async { list(albums.copy(searchTerm = words), page, items::album).items }
            val foundArtists = async { artists(page, GetAlbumArtistsRequest(searchTerm = words)).items }
            SearchHits(foundSongs.await(), foundAlbums.await(), foundArtists.await())
        }
    }

    override val convertsStreams get() = true

    override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation {
        val id = mapOf("itemId" to uuid(itemOf(song, ItemKind.Song)))
        val url = when (quality) {
            StreamQuality.Original -> client.createUrl("/Audio/{itemId}/stream", id, mapOf("static" to true))
            is StreamQuality.Converted -> client.createUrl(
                "/Audio/{itemId}/universal",
                id,
                mapOf(
                    "userId" to user,
                    "deviceId" to client.deviceInfo.id,
                    // A file that already is this format and small enough is sent as it is.
                    "container" to quality.format,
                    "audioCodec" to quality.format,
                    "transcodingContainer" to quality.format,
                    "transcodingProtocol" to "http",
                    "maxStreamingBitrate" to quality.maxBitRate * 1000,
                    "enableRedirection" to false,
                ),
            )
        }
        return MediaLocation.Http(url, client.loginHeaders(), "$song:$quality")
    }

    override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation {
        val (item, tag) = itemOf(cover, ItemKind.Cover).split('/').takeIf { it.size == 2 } ?: throw notFound("cover")
        val url = client.imageApi.getItemImageUrl(uuid(item), ImageType.PRIMARY, maxWidth = sizePx, tag = tag)
        return MediaLocation.Http(url, client.loginHeaders(), "$cover:$sizePx")
    }

    override val genres = object : Genres {
        override suspend fun all(): List<SourceGenre> = everything { page ->
            translated {
                client.genreApi.getGenres(
                    startIndex = page.offset,
                    limit = page.limit,
                    userId = user,
                    includeItemTypes = listOf(BaseItemKind.AUDIO),
                    sortBy = listOf(ItemSortBy.SORT_NAME),
                ).content.listing(page, items::genre)
            }
        }

        override suspend fun songs(genre: SourceKey, page: Page) =
            list(this@JellyfinSource.songs.by(ItemSortBy.SORT_NAME).copy(genreIds = listOf(uuid(itemOf(genre, ItemKind.Genre)))), page, items::song)
    }

    override val playlists = object : Playlists {
        private val all = GetItemsRequest(
            userId = user,
            recursive = true,
            includeItemTypes = listOf(BaseItemKind.PLAYLIST),
            // Only its owner may delete a playlist, which tells the own ones from those others share.
            fields = listOf(ItemFields.CHILD_COUNT, ItemFields.CAN_DELETE),
            sortBy = listOf(ItemSortBy.SORT_NAME),
        )

        override suspend fun all(): List<SourcePlaylist> = everything { page -> list(all, page, items::playlist) }

        /** A playlist can hold films too, so the pages are Jellyfin's and what isn't a song is left out. */
        override suspend fun songs(playlist: SourceKey, page: Page): Listing<SourceSong> = translated {
            val id = uuid(itemOf(playlist, ItemKind.Playlist))
            val rows = client.playlistApi.getPlaylistItems(id, user, page.offset, page.limit, songs.fields).content.listing(page) { it }
            val audio = rows.items.filter { it.type == BaseItemKind.AUDIO }
            Listing(audio.map(items::song), rows.next, rows.total?.minus(rows.items.size - audio.size))
        }

        override val editor = JellyfinPlaylistEditor(this@JellyfinSource, client, user)
    }

    override val favourites = object : Favourites {
        override val kinds = setOf(ItemKind.Song, ItemKind.Album, ItemKind.Artist)

        override suspend fun all(): SearchHits = coroutineScope {
            val likedSongs = async { everything { page -> list(songs.by(ItemSortBy.SORT_NAME).copy(isFavorite = true), page, items::song) } }
            val likedAlbums = async { everything { page -> list(albums.by(ItemSortBy.SORT_NAME).copy(isFavorite = true), page, items::album) } }
            val likedArtists = async { everything { page -> artists(page, GetAlbumArtistsRequest(isFavorite = true)) } }
            SearchHits(likedSongs.await(), likedAlbums.await(), likedArtists.await())
        }

        override suspend fun set(item: SourceKey, favourite: Boolean) {
            if (item.kind !in kinds) throw notSupported("favourite ${item.kind}")
            val id = uuid(itemOf(item, item.kind))
            translated { if (favourite) client.userDataApi.markFavoriteItem(id, user) else client.userDataApi.unmarkFavoriteItem(id, user) }
        }
    }

    /**
     * Counted by marking the song as played, which takes the time it was played at, so late reports are
     * right. What is playing isn't shown: Jellyfin's call for that also counts a play, which would make two.
     */
    override val plays: PlayReports = QueuedPlays(
        this,
        playsFile,
        PlayTarget(
            account = info.id,
            send = { song, at ->
                val time = LocalDateTime.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault())
                translated { client.userDataApi.markPlayedItem(uuid(song), user, time) }
            },
            lastPlayedMs = { song -> translated { client.libraryApi.getItem(uuid(song), user) }.content.userData?.lastPlayedDate?.toEpochMs() },
        ),
    )

    override val mixes = object : Mixes {
        override val kinds = setOf(ItemKind.Song, ItemKind.Album, ItemKind.Artist)

        override suspend fun similar(to: SourceKey, count: Int): List<SourceSong> {
            if (to.kind !in kinds) throw notSupported("mix of ${to.kind}")
            val id = uuid(itemOf(to, to.kind))
            return translated { client.instantMixApi.getInstantMixFromItem(id, user, count, songs.fields) }.content.items
                .filter { it.type == BaseItemKind.AUDIO }.map(items::song)
        }
    }

    override val lyrics = object : LyricsReader {
        override suspend fun lyrics(song: SourceKey): Lyrics? = try {
            items.lyrics(translated { client.lyricApi.getLyrics(uuid(itemOf(song, ItemKind.Song))) }.content)
        } catch (e: SourceException) {
            if (e.problem == Problem.NotFound) null else throw e
        }
    }

    private suspend fun item(key: SourceKey, kind: ItemKind): BaseItemDto =
        translated { client.libraryApi.getItem(uuid(itemOf(key, kind)), user) }.content

    private suspend fun <T> list(request: GetItemsRequest, page: Page, change: (BaseItemDto) -> T): Listing<T> =
        translated { client.libraryApi.getItems(request.copy(startIndex = page.offset, limit = page.limit)) }.content.listing(page, change)

    private fun <T> BaseItemDtoQueryResult.listing(page: Page, change: (BaseItemDto) -> T): Listing<T> =
        Listing.of(items.map(change), page, totalRecordCount)

    private fun GetItemsRequest.by(vararg order: ItemSortBy, down: Boolean = false) =
        copy(sortBy = order.toList(), sortOrder = listOf(if (down) SortOrder.DESCENDING else SortOrder.ASCENDING))

    /** Jellyfin writes some ids without their dashes, such as a new playlist's. */
    internal fun uuid(id: String): UUID = try {
        UUID.fromString(if (id.length == 32) id.replace(DASHLESS, "$1-$2-$3-$4-$5") else id)
    } catch (_: IllegalArgumentException) {
        throw notFound("item")
    }

    private companion object {
        val DASHLESS = Regex("(.{8})(.{4})(.{4})(.{4})(.{12})")
    }
}
