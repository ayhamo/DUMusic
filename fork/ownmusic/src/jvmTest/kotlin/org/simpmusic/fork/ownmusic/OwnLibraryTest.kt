/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.simpmusic.fork.sources.Genres
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class OwnLibraryTest {
    private val source = Shop("a", songs = 450)
    private val library = OwnLibrary { key -> source.takeIf { it.info.id == key.source } }

    @Test
    fun aLongGenreComesInPartsAndPlaysWhole() = runBlocking<Unit> {
        val first = library.page(source.genre)
        assertEquals("Jazz", first.title)
        assertEquals(200, first.songs.size)
        assertEquals(400, library.more(first).songs.size)
        assertEquals(450, library.everySong(first).size)
        assertNull(library.more(library.more(first)).next)
    }

    @Test
    fun anArtistPlaysAllAlbumsInOrder() = runBlocking<Unit> {
        val page = library.page(source.artist)
        assertEquals(6, page.albums.size)
        assertEquals((0..5).map { "Song of album $it" }, library.everySong(page).map { it.title })
    }

    @Test
    fun aSourceThatFailsDoesNotHideTheOthers() = runBlocking<Unit> {
        val broken = Shop("b", songs = 1, fails = true)
        assertEquals(1, library.search(listOf(broken, source), "x").songs.size)
        assertEquals(listOf(AlbumOrder.Newest), library.shelves(listOf(broken, source)).map { it.order })
    }

    @Test
    fun listsAreOnlyWhatTheSourceHas() {
        assertEquals(listOf(OwnList.Songs, OwnList.Albums, OwnList.Artists, OwnList.Genres), source.lists)
    }

    @Test
    fun aRemovedSourceSaysSo() = runBlocking<Unit> {
        val gone = assertFailsWith<SourceException> { library.page(SourceKey("gone", ItemKind.Album, "1")) }
        assertEquals(Problem.Login, gone.problem)
    }

    @Test
    fun aPageAsksForItsNameAndSongsAtOnce() = runBlocking<Unit> {
        val mix = SourceKey("a", ItemKind.Playlist, "mix")
        val song = SourceSong(SourceKey("a", ItemKind.Song, "1"), "One")
        val askedMix = CompletableDeferred<Unit>()
        val askedGenre = CompletableDeferred<Unit>()
        // The names come only once the songs were asked for.
        val slow = object : MusicSource by source {
            override val playlists = object : Playlists {
                override suspend fun all(): List<SourcePlaylist> {
                    askedMix.await()
                    return listOf(SourcePlaylist(mix, "Mix"))
                }

                override suspend fun songs(playlist: SourceKey, page: Page): Listing<SourceSong> {
                    askedMix.complete(Unit)
                    return Listing.cut(listOf(song), page)
                }
            }
            override val genres = object : Genres {
                override suspend fun all(): List<SourceGenre> {
                    askedGenre.await()
                    return listOf(SourceGenre(source.genre, "Jazz"))
                }

                override suspend fun songs(genre: SourceKey, page: Page): Listing<SourceSong> {
                    askedGenre.complete(Unit)
                    return Listing.cut(listOf(song), page)
                }
            }
        }
        val pages = withTimeout(5_000) { listOf(mix, source.genre).map { OwnLibrary { slow }.page(it) } }
        assertEquals(listOf("Mix" to 1, "Jazz" to 1), pages.map { it.title to it.songs.size })
    }

    @Test
    fun aGenreThatIsGoneSaysSoWhateverItsSongsSay() = runBlocking<Unit> {
        val without = object : MusicSource by source {
            override val genres = object : Genres {
                override suspend fun all(): List<SourceGenre> {
                    delay(20) // so the songs fail first
                    return emptyList()
                }

                override suspend fun songs(genre: SourceKey, page: Page): Listing<SourceSong> = throw SourceException(Problem.Server, "No such genre")
            }
        }
        assertEquals(Problem.NotFound, assertFailsWith<SourceException> { OwnLibrary { without }.page(source.genre) }.problem)
    }

    private class Shop(id: String, private val songs: Int, private val fails: Boolean = false) : MusicSource {
        override val info = SourceInfo(id, SourceKind.Navidrome, "Shop $id")
        override val songOrders = listOf(SongOrder.Name)
        override val albumOrders = listOf(AlbumOrder.Name, AlbumOrder.Newest)
        val genre = SourceKey(id, ItemKind.Genre, "jazz")
        val artist = SourceKey(id, ItemKind.Artist, "1")

        private fun album(number: Int) = SourceAlbum(SourceKey(info.id, ItemKind.Album, "$number"), "Album $number")

        private fun song(name: String) = SourceSong(SourceKey(info.id, ItemKind.Song, name), name)

        private fun <T> answer(value: T): T = if (fails) throw SourceException(Problem.Unreachable, "No answer") else value

        override val genres = object : Genres {
            override suspend fun all() = listOf(SourceGenre(genre, "Jazz", songs))

            override suspend fun songs(genre: SourceKey, page: Page) = Listing.cut(List(songs) { song("$it") }, page)
        }

        override suspend fun check() = Unit

        override suspend fun songs(order: SongOrder, page: Page) = answer(Listing.cut(listOf(song("1")), page))

        override suspend fun albums(order: AlbumOrder, page: Page) = answer(Listing.cut(listOf(album(1)), page))

        override suspend fun artists(page: Page) = answer(Listing.cut(listOf(SourceArtist(artist, "One")), page))

        override suspend fun song(key: SourceKey) = song(key.item)

        override suspend fun album(key: SourceKey) = AlbumPage(album(key.item.toInt()), listOf(song("Song of album ${key.item}")))

        override suspend fun artist(key: SourceKey) = ArtistPage(SourceArtist(key, "One"), List(6, ::album))

        override suspend fun search(query: String, page: Page) = answer(SearchHits(songs = listOf(song(query))))

        override suspend fun stream(song: SourceKey, quality: StreamQuality): MediaLocation = error("not in this test")

        override suspend fun cover(cover: SourceKey, sizePx: Int?): MediaLocation = error("not in this test")
    }
}
