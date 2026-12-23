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

import org.simpmusic.fork.sources.Favourites
import org.simpmusic.fork.sources.Genres
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.PlayReports
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.Mixes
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
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** An Emby server. Its lyrics have no call of their own, so there are none here. */
internal class EmbySource(
    override val info: SourceInfo,
    private val client: EmbyClient,
    private val user: String,
    playsFile: File,
) : MusicSource {
    private val items = EmbyItems(info.id)

    override suspend fun check() {
        client.list(library, songs + ("Limit" to 1))
    }

    private val library = "Users/$user/Items"
    private val songs = mapOf("Recursive" to true, "IncludeItemTypes" to "Audio", "Fields" to "MediaSources,Genres,DateCreated,ProductionYear")
    private val albums = mapOf("Recursive" to true, "IncludeItemTypes" to "MusicAlbum", "Fields" to "DateCreated,ChildCount,ProductionYear")

    override val songOrders = SongOrder.entries - SongOrder.Unsorted

    override suspend fun songs(order: SongOrder, page: Page): Listing<SourceSong> {
        val sort = when (order) {
            SongOrder.Name -> by("SortName")
            SongOrder.Newest -> by("DateCreated", down = true)
            SongOrder.MostPlayed -> by("PlayCount", down = true)
            SongOrder.RecentlyPlayed -> by("DatePlayed", down = true)
            SongOrder.Random -> by("Random")
            SongOrder.Unsorted -> throw notSupported("order $order")
        }
        return list(library, songs + sort, page, items::song).onceIf(order == SongOrder.Random)
    }

    /** Emby counts plays of songs, not of albums. */
    override val albumOrders = listOf(AlbumOrder.Name, AlbumOrder.Artist, AlbumOrder.Newest, AlbumOrder.Random)

    override suspend fun albums(order: AlbumOrder, page: Page): Listing<SourceAlbum> {
        val sort = when (order) {
            AlbumOrder.Name -> by("SortName")
            AlbumOrder.Artist -> by("AlbumArtist,SortName")
            AlbumOrder.Newest -> by("DateCreated", down = true)
            AlbumOrder.Random -> by("Random")
            else -> throw notSupported("order $order")
        }
        return list(library, albums + sort, page, items::album).onceIf(order == AlbumOrder.Random)
    }

    override suspend fun artists(page: Page): Listing<SourceArtist> = artists(page, emptyMap())

    private suspend fun artists(page: Page, params: Map<String, Any?>) =
        list("Artists/AlbumArtists", params + by("SortName") + mapOf("UserId" to user, "Recursive" to true), page, items::artist)

    override suspend fun song(key: SourceKey): SourceSong = items.song(item(key, ItemKind.Song))

    override suspend fun album(key: SourceKey): AlbumPage {
        val album = item(key, ItemKind.Album)
        val inside = songs + by("ParentIndexNumber,IndexNumber,SortName") + ("ParentId" to album.id)
        return AlbumPage(items.album(album), everything { list(library, inside, it, items::song) })
    }

    override suspend fun artist(key: SourceKey): ArtistPage {
        val artist = item(key, ItemKind.Artist)
        val own = albums + by("ProductionYear,SortName", down = true) + ("AlbumArtistIds" to artist.id)
        return ArtistPage(items.artist(artist), everything { list(library, own, it, items::album) })
    }

    override suspend fun search(query: String, page: Page): SearchHits {
        val words = "SearchTerm" to query.trim().ifEmpty { return SearchHits() }
        return SearchHits(
            list(library, songs + words, page, items::song).items,
            list(library, albums + words, page, items::album).items,
            artists(page, mapOf(words)).items,
        )
    }

    override val convertsStreams get() = true

    override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation {
        val path = "Audio/${itemOf(song, ItemKind.Song)}"
        val url = when (quality) {
            StreamQuality.Original -> client.url("$path/stream", mapOf("static" to true))
            is StreamQuality.Converted -> client.url(
                "$path/universal",
                mapOf(
                    "UserId" to user,
                    "DeviceId" to client.deviceId,
                    // A file that already is this format and small enough is sent as it is.
                    "Container" to quality.format,
                    "AudioCodec" to quality.format,
                    "TranscodingContainer" to quality.format,
                    "TranscodingProtocol" to "http",
                    "MaxStreamingBitrate" to quality.maxBitRate * 1000,
                ),
            )
        }
        return MediaLocation.Http(url.toString(), client.headers, "$song:$quality")
    }

    override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation {
        val (item, tag) = itemOf(cover, ItemKind.Cover).split('/').takeIf { it.size == 2 } ?: throw notFound("cover")
        val url = client.url("Items/$item/Images/Primary", mapOf("maxWidth" to sizePx, "tag" to tag))
        return MediaLocation.Http(url.toString(), client.headers, "$cover:$sizePx")
    }

    override val genres = object : Genres {
        override suspend fun all(): List<SourceGenre> = everything {
            list("MusicGenres", by("SortName") + mapOf("UserId" to user, "Recursive" to true), it, items::genre)
        }

        override suspend fun songs(genre: SourceKey, page: Page) =
            list(library, songs + by("SortName") + ("GenreIds" to itemOf(genre, ItemKind.Genre)), page, items::song)
    }

    override val playlists = object : Playlists {
        private val all = mapOf("Recursive" to true, "IncludeItemTypes" to "Playlist", "Fields" to "ChildCount,CanDelete") + by("SortName")

        override suspend fun all(): List<SourcePlaylist> = everything { list(library, all, it, items::playlist) }

        /** A playlist can hold films too, so the pages are Emby's and what isn't a song is left out. */
        override suspend fun songs(playlist: SourceKey, page: Page): Listing<SourceSong> {
            val path = "Playlists/${itemOf(playlist, ItemKind.Playlist)}/Items"
            val rows = list(path, mapOf("UserId" to user, "Fields" to songs["Fields"]), page) { it }
            val audio = rows.items.filter { it.type == "Audio" }
            return Listing(audio.map(items::song), rows.next, rows.total?.minus(rows.items.size - audio.size))
        }

        override val editor = EmbyPlaylistEditor(this@EmbySource, client, user)
    }

    override val favourites = object : Favourites {
        override val kinds = setOf(ItemKind.Song, ItemKind.Album, ItemKind.Artist)
        private val only = by("SortName") + ("Filters" to "IsFavorite")

        override suspend fun all() = SearchHits(
            everything { list(library, songs + only, it, items::song) },
            everything { list(library, albums + only, it, items::album) },
            everything { artists(it, only) },
        )

        override suspend fun set(item: SourceKey, favourite: Boolean) {
            if (item.kind !in kinds) throw notSupported("favourite ${item.kind}")
            val path = "Users/$user/FavoriteItems/${itemOf(item, item.kind)}"
            if (favourite) client.post(path) else client.delete(path)
        }
    }

    override val mixes = object : Mixes {
        override val kinds = setOf(ItemKind.Song, ItemKind.Album, ItemKind.Artist)

        override suspend fun similar(to: SourceKey, count: Int): List<SourceSong> {
            if (to.kind !in kinds) throw notSupported("mix of ${to.kind}")
            val params = mapOf("UserId" to user, "Fields" to songs["Fields"], "Limit" to count)
            return client.list("Items/${itemOf(to, to.kind)}/InstantMix", params).items.filter { it.type == "Audio" }.map(items::song)
        }
    }

    /** Counted by marking the song as played at its time. What is playing isn't shown: that call may count a play too. */
    override val plays: PlayReports = QueuedPlays(
        this,
        playsFile,
        PlayTarget(
            account = info.id,
            send = { song, at -> client.post("Users/$user/PlayedItems/$song", mapOf("DatePlayed" to PLAYED.format(Instant.ofEpochMilli(at)))) },
            lastPlayedMs = { song -> epochMs(client.item("$library/$song").userData?.lastPlayed) },
        ),
    )

    private suspend fun item(key: SourceKey, kind: ItemKind) = client.item("$library/${itemOf(key, kind)}")

    private suspend fun <T> list(path: String, params: Map<String, Any?>, page: Page, change: (EmbyItem) -> T): Listing<T> {
        val answer = client.list(path, params + mapOf("StartIndex" to page.offset, "Limit" to page.limit))
        return Listing.of(answer.items.map(change), page, answer.total)
    }

    private fun by(order: String, down: Boolean = false) =
        mapOf("SortBy" to order, "SortOrder" to if (down) "Descending" else "Ascending")

    private companion object {
        val PLAYED: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss").withZone(ZoneOffset.UTC)
    }
}
