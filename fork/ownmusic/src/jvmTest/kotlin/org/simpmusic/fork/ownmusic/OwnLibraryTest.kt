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

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.sources.Genres
import org.simpmusic.fork.sources.MusicSource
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
