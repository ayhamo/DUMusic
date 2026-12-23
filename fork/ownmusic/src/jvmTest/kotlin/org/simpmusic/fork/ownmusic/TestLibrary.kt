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
package org.simpmusic.fork.ownmusic

import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.MemoryReader
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.AlbumPage
import org.simpmusic.fork.sources.model.ArtistPage
import org.simpmusic.fork.sources.model.FileFacts
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import java.util.concurrent.CopyOnWriteArrayList

fun key(kind: ItemKind, item: String) = SourceKey("test", kind, item)

fun song(name: String, size: Long = 5, album: String? = null) = SourceSong(
    key(ItemKind.Song, name),
    name,
    album = album,
    albumKey = album?.let { key(ItemKind.Album, it) },
    file = FileFacts(sizeBytes = size, extension = "mp3"),
)

/** A server whose albums and playlists a test can change, and which can be off. */
class TestLibrary : MusicSource {
    val albums = LinkedHashMap<String, List<SourceSong>>()
    val lists = LinkedHashMap<String, List<SourceSong>>()

    /** What a playlist says it holds, when that isn't what it gives. */
    var claimed: Int? = null
    var off = false
    val broken = HashSet<String>()
    val streamed = CopyOnWriteArrayList<String>()
    val qualities = CopyOnWriteArrayList<StreamQuality>()

    override val info = SourceInfo("test", SourceKind.Navidrome, "Test")
    override val songOrders = listOf(SongOrder.Unsorted)
    override val albumOrders = listOf(AlbumOrder.Name)
    override val convertsStreams = true

    private fun awake() {
        if (off) throw SourceException(Problem.Unreachable, "The server doesn't answer")
    }

    override suspend fun check() = awake()

    override suspend fun songs(order: SongOrder, page: Page) = awake().let { Listing.cut(albums.values.flatten(), page) }

    override suspend fun albums(order: AlbumOrder, page: Page) = awake().let { Listing.cut(albums.keys.map(::describe), page) }

    override suspend fun artists(page: Page) = Listing.cut(emptyList<SourceArtist>(), page)

    override suspend fun song(key: SourceKey) = awake().let { albums.values.flatten().find { it.key == key } ?: throw gone() }

    override suspend fun album(key: SourceKey) = awake().let { AlbumPage(describe(key.item), albums[key.item] ?: throw gone()) }

    override suspend fun artist(key: SourceKey): ArtistPage = throw gone()

    override suspend fun search(query: String, page: Page) = SearchHits()

    override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation {
        awake()
        streamed += song.item
        qualities += quality
        if (song.item in broken) throw SourceException(Problem.Server, "Broken")
        return MediaLocation.Reader(song.toString()) { MemoryReader("bytes".encodeToByteArray()) }
    }

    override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation = MediaLocation.Reader(cover.toString()) { MemoryReader(byteArrayOf(1)) }

    override val playlists = object : Playlists {
        override suspend fun all() = awake().let { lists.map { (name, songs) -> SourcePlaylist(key(ItemKind.Playlist, name), name, claimed ?: songs.size) } }

        override suspend fun songs(playlist: SourceKey, page: Page) =
            awake().let { Listing.cut(lists[playlist.item] ?: throw gone(), page).let { if (claimed == null) it else it.copy(total = claimed) } }
    }

    private fun describe(name: String) = SourceAlbum(key(ItemKind.Album, name), name, songCount = albums[name]?.size)

    private fun gone() = SourceException(Problem.NotFound, "Gone")
}
