/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.plex

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.simpmusic.fork.sources.Genres
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.PlayReports
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.Mixes
import org.simpmusic.fork.sources.Ratings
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
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.sources.notFound
import org.simpmusic.fork.sources.notSupported
import org.simpmusic.fork.sources.plays.PlayTarget
import org.simpmusic.fork.sources.plays.QueuedPlays
import java.io.File
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * A Plex server's music. Plex has star ratings but no favourites, and its lyrics and conversion need
 * calls made for its own apps, so those parts are left out.
 */
internal class PlexSource(override val info: SourceInfo, private val client: PlexClient, playsFile: File) : MusicSource {
    private val items = PlexItems(info.id)

    /** The numbers Plex has for its types. */
    private enum class Type(val number: Int) { Artist(8), Album(9), Song(10) }

    override suspend fun check() {
        if (musicLibraries(fresh = true).isEmpty()) throw SourceException(Problem.NotFound, "That Plex server has no music library this account can see")
    }

    override val songOrders = SongOrder.entries - SongOrder.Unsorted

    override suspend fun songs(order: SongOrder, page: Page): Listing<SourceSong> {
        val sort = when (order) {
            SongOrder.Name -> "titleSort"
            SongOrder.Newest -> "addedAt:desc"
            SongOrder.MostPlayed -> "viewCount:desc"
            SongOrder.RecentlyPlayed -> "lastViewedAt:desc"
            SongOrder.Random -> "random"
            SongOrder.Unsorted -> throw notSupported("order $order")
        }
        return list(Type.Song, mapOf("sort" to sort), page, items::song).onceIf(order == SongOrder.Random)
    }

    override val albumOrders = AlbumOrder.entries

    override suspend fun albums(order: AlbumOrder, page: Page): Listing<SourceAlbum> {
        val sort = when (order) {
            AlbumOrder.Name -> "titleSort"
            AlbumOrder.Artist -> "artist.titleSort,album.titleSort"
            AlbumOrder.Newest -> "addedAt:desc"
            AlbumOrder.MostPlayed -> "viewCount:desc"
            AlbumOrder.RecentlyPlayed -> "lastViewedAt:desc"
            AlbumOrder.Random -> "random"
        }
        return list(Type.Album, mapOf("sort" to sort), page, items::album).onceIf(order == AlbumOrder.Random)
    }

    override suspend fun artists(page: Page): Listing<SourceArtist> = list(Type.Artist, mapOf("sort" to "titleSort"), page, items::artist)

    override suspend fun song(key: SourceKey): SourceSong = items.song(item(key, ItemKind.Song))

    override suspend fun album(key: SourceKey) = AlbumPage(items.album(item(key, ItemKind.Album)), children(key).map(items::song))

    override suspend fun artist(key: SourceKey) = ArtistPage(items.artist(item(key, ItemKind.Artist)), children(key).map(items::album))

    override suspend fun search(query: String, page: Page): SearchHits {
        val title = mapOf("title" to query.trim().ifEmpty { return SearchHits() })
        val within = musicLibraries()
        return coroutineScope {
            val foundSongs = async { list(Type.Song, title, page, items::song, within).items }
            val foundAlbums = async { list(Type.Album, title, page, items::album, within).items }
            val foundArtists = async { list(Type.Artist, title, page, items::artist, within).items }
            SearchHits(foundSongs.await(), foundAlbums.await(), foundArtists.await())
        }
    }

    /** The song has to be asked for first: only its entry says where its file is. */
    override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation {
        val file = item(song, ItemKind.Song).media.firstNotNullOfOrNull { media -> media.parts.firstNotNullOfOrNull { it.key } }
            ?: throw notFound("song")
        return MediaLocation.Http(client.url(file).toString(), client.headers, "$song:$file")
    }

    override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation {
        val path = itemOf(cover, ItemKind.Cover).takeIf { COVER_PATH.matches(it) } ?: throw notFound("cover")
        val url = if (sizePx == null) client.url(path) else {
            client.url("/photo/:/transcode", mapOf("url" to path, "width" to sizePx, "height" to sizePx, "minSize" to 1))
        }
        return MediaLocation.Http(url.toString(), client.headers, "$cover:$sizePx")
    }

    /** Plex gives genres to albums. A genre's id only counts within its library, so the key has both. */
    override val genres = object : Genres {
        override suspend fun all(): List<SourceGenre> = musicLibraries().flatMap { library ->
            inLibrary("$library/genre", mapOf("type" to Type.Album.number)).groups
                .map { SourceGenre(SourceKey(info.id, ItemKind.Genre, "$library/${it.key.substringAfterLast('=')}"), it.title) }
        }

        override suspend fun songs(genre: SourceKey, page: Page): Listing<SourceSong> {
            val (library, id) = itemOf(genre, ItemKind.Genre).split('/').takeIf { it.size == 2 } ?: throw notFound("genre")
            return list(Type.Song, mapOf("album.genre" to id, "sort" to "titleSort"), page, items::song, listOf(library))
        }
    }

    override val playlists = object : Playlists {
        override suspend fun all(): List<SourcePlaylist> =
            client.get("/playlists", mapOf("playlistType" to "audio")).items.map(items::playlist)

        override suspend fun songs(playlist: SourceKey, page: Page): Listing<SourceSong> {
            val answer = client.get("/playlists/${itemOf(playlist, ItemKind.Playlist)}/items", page.params())
            return Listing.of(answer.items.map(items::song), page, answer.totalSize)
        }

        override val editor = PlexPlaylistEditor(this@PlexSource, client)
    }

    /** Plex counts to 10, two for a star. */
    override val ratings = object : Ratings {
        override suspend fun set(song: SourceKey, stars: Int) {
            require(stars in 0..5) { "A rating is 0 to 5" }
            // -1 is Plex's word for no rating.
            val rating = if (stars == 0) -1 else stars * 2
            client.put("/:/rate", mapOf("identifier" to LIBRARY, "key" to itemOf(song, ItemKind.Song), "rating" to rating))
        }
    }

    /** Songs that sound alike. Only a server that has analysed its music for that knows any. */
    override val mixes = object : Mixes {
        override val kinds = setOf(ItemKind.Song)

        override suspend fun similar(to: SourceKey, count: Int): List<SourceSong> =
            client.get("/library/metadata/${itemOf(to, ItemKind.Song)}/nearest", mapOf("limit" to count)).items.map(items::song)
    }

    /** Plex counts a play when it is told of one and always takes the present as its time. */
    override val plays: PlayReports = QueuedPlays(
        this,
        playsFile,
        PlayTarget(
            account = info.id,
            send = { song, _ -> client.call("/:/scrobble", mapOf("identifier" to LIBRARY, "key" to song)) },
            lastPlayedMs = { song -> metadata(song).lastViewedAt?.times(1000) },
        ),
    )

    private class Libraries(val keys: List<String>, val at: TimeMark)

    @Volatile
    private var known: Libraries? = null

    /** Asked for again after [LIBRARIES_FOR], at a [check], and when one of them is gone. An empty answer isn't kept. */
    private suspend fun musicLibraries(fresh: Boolean = false): List<String> {
        if (!fresh) known?.takeIf { it.at.elapsedNow() < LIBRARIES_FOR }?.let { return it.keys }
        val keys = client.get("/library/sections").groups.filter { it.type == "artist" }.map { it.key }
        known = if (keys.isEmpty()) null else Libraries(keys, TimeSource.Monotonic.markNow())
        return keys
    }

    private suspend fun inLibrary(path: String, params: Map<String, Any?>): PlexContent = try {
        client.get("/library/sections/$path", params)
    } catch (e: SourceException) {
        if (e.problem == Problem.NotFound) known = null
        throw e
    }

    private suspend fun item(key: SourceKey, kind: ItemKind): PlexItem = metadata(itemOf(key, kind))

    private suspend fun metadata(id: String): PlexItem = client.get("/library/metadata/$id").items.firstOrNull() ?: throw notFound("item")

    private suspend fun children(key: SourceKey) = client.get("/library/metadata/${key.item}/children").items

    /** Most servers have one music library. With several, their lists come one after the other. */
    private suspend fun <T> list(
        type: Type,
        params: Map<String, Any?>,
        page: Page,
        change: (PlexItem) -> T,
        libraries: List<String>? = null,
    ): Listing<T> {
        val found = mutableListOf<T>()
        var before = 0
        for (library in libraries ?: musicLibraries()) {
            val part = Page((page.offset + found.size - before).coerceAtLeast(0), page.limit - found.size)
            val answer = inLibrary("$library/all", params + ("type" to type.number) + part.params())
            found += answer.items.map(change)
            before += answer.totalSize ?: (part.offset + answer.items.size)
            if (found.size >= page.limit) return Listing(found, page.copy(offset = page.offset + found.size))
        }
        return Listing(found, next = null, total = before)
    }

    internal fun Page.params() = mapOf("X-Plex-Container-Start" to offset, "X-Plex-Container-Size" to limit)

    internal companion object {
        const val LIBRARY = "com.plexapp.plugins.library"
        private val LIBRARIES_FOR = 5.minutes
    }
}
