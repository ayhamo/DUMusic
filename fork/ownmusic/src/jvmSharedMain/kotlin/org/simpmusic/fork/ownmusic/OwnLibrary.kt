/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.supervisorScope
import org.simpmusic.fork.ownmusic.kept.KeptView
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.AlbumOrder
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
import org.simpmusic.fork.sources.model.SourceStation

/** One row of a list in the library. */
sealed interface OwnItem {
    val key: SourceKey

    data class Song(val song: SourceSong) : OwnItem {
        override val key get() = song.key
    }

    data class Album(val album: SourceAlbum) : OwnItem {
        override val key get() = album.key
    }

    data class Artist(val artist: SourceArtist) : OwnItem {
        override val key get() = artist.key
    }

    data class Playlist(val playlist: SourcePlaylist) : OwnItem {
        override val key get() = playlist.key
    }

    data class Genre(val genre: SourceGenre) : OwnItem {
        override val key get() = genre.key
    }

    data class Station(val station: SourceStation) : OwnItem {
        override val key get() = station.key
    }
}

/** The lists of a source, in the order the library shows them. */
enum class OwnList { Songs, Albums, Artists, Playlists, Genres, Radio }

/** The lists this source has. */
val MusicSource.lists: List<OwnList>
    get() = OwnList.entries.filter {
        when (it) {
            OwnList.Playlists -> playlists != null
            OwnList.Genres -> genres != null
            OwnList.Radio -> radio != null
            else -> true
        }
    }

/** The page of an album, artist, playlist or genre. [next] is where its songs go on, null when all are here. */
data class OwnPage(
    val key: SourceKey,
    val title: String,
    val subtitle: String,
    val cover: SourceKey?,
    val songs: List<SourceSong> = emptyList(),
    val albums: List<SourceAlbum> = emptyList(),
    val next: Page? = null,
    /** Whether it is a playlist that [OwnPlaylists] may change. */
    val editable: Boolean = false,
)

/** A row of albums on Home. */
data class OwnShelf(val source: String, val order: AlbumOrder, val albums: List<SourceAlbum>)

/** A few of each, to stand above everything YouTube finds. */
fun SearchHits.few(): List<OwnItem> =
    artists.take(1).map { OwnItem.Artist(it) } + songs.take(4).map { OwnItem.Song(it) } + albums.take(2).map { OwnItem.Album(it) }

/** Reads the user's sources the way the screens show them. Throws a [SourceException] when a source fails. */
class OwnLibrary(
    /** What is kept offline of a source, and which of both to show now. */
    private val view: KeptView? = null,
    private val sourceOf: suspend (SourceKey) -> MusicSource?,
) {
    suspend fun list(source: MusicSource, list: OwnList, songOrder: SongOrder?, albumOrder: AlbumOrder?, page: Page): Listing<OwnItem> =
        listNow(shown(source), list, songOrder, albumOrder, page)

    private suspend fun listNow(source: MusicSource, list: OwnList, songOrder: SongOrder?, albumOrder: AlbumOrder?, page: Page): Listing<OwnItem> =
        when (list) {
            // Offline a list can't be sorted by what only the server counts.
            OwnList.Songs -> source.songs(songOrder.takeIf(source.songOrders::contains) ?: source.songOrders.first(), page).map { OwnItem.Song(it) }
            OwnList.Albums -> source.albums(albumOrder.takeIf(source.albumOrders::contains) ?: source.albumOrders.first(), page).map { OwnItem.Album(it) }
            OwnList.Artists -> source.artists(page).map { OwnItem.Artist(it) }
            OwnList.Playlists -> whole(source.playlists?.all().orEmpty().map { OwnItem.Playlist(it) }, page)
            OwnList.Genres -> whole(source.genres?.all().orEmpty().map { OwnItem.Genre(it) }, page)
            OwnList.Radio -> whole(source.radio?.stations().orEmpty().map { OwnItem.Station(it) }, page)
        }

    /** Of a server that doesn't answer, what is kept of [key]. */
    suspend fun page(key: SourceKey): OwnPage {
        val source = source(key)
        return try {
            page(source, key)
        } catch (e: SourceException) {
            if (e.problem != Problem.Unreachable) throw e
            answerOrNull { view?.keptOf(source)?.let { page(it, key) } } ?: throw e
        }
    }

    private suspend fun page(source: MusicSource, key: SourceKey): OwnPage =
        when (key.kind) {
            ItemKind.Album -> source.album(key).let { found ->
                val album = found.album
                val by = album.artists.joinToString(", ") { it.name }
                OwnPage(key, album.name, listOfNotNull(by.ifEmpty { null }, album.year?.toString()).joinToString(" · "), album.cover, found.songs)
            }
            ItemKind.Artist -> source.artist(key).let { OwnPage(key, it.artist.name, source.info.name, it.artist.cover, albums = it.albums) }
            ItemKind.Playlist -> {
                val (playlist, songs) = withSongs(source, key) { source.playlists?.all()?.find { it.key == key } }
                OwnPage(key, playlist.name, source.info.name, playlist.cover, songs.items, next = songs.next, editable = playlist.editable && source.playlists?.editor != null)
            }
            ItemKind.Genre -> {
                val (genre, songs) = withSongs(source, key) { source.genres?.all()?.find { it.key == key } }
                OwnPage(key, genre.name, source.info.name, null, songs.items, next = songs.next)
            }
            ItemKind.Song, ItemKind.Cover, ItemKind.Radio -> throw gone()
        }

    /**
     * What [find] gives for [key], and its first songs. Both are asked for at once, as neither needs the other.
     * When both fail, the error is that of [find]: in a supervisorScope the other one shows only at await().
     */
    private suspend fun <T : Any> withSongs(source: MusicSource, key: SourceKey, find: suspend () -> T?): Pair<T, Listing<SourceSong>> =
        supervisorScope {
            val first = async { songs(source, key, Page(limit = PAGE)) }
            val found = find() ?: throw gone()
            found to first.await()
        }

    /** A part of the songs of a playlist or a genre. */
    suspend fun songs(key: SourceKey, page: Page): Listing<SourceSong> = songs(source(key), key, page)

    /** [page] with the next part of its songs. */
    suspend fun more(page: OwnPage): OwnPage {
        val songs = songs(page.key, page.next ?: return page)
        return page.copy(songs = page.songs + songs.items, next = songs.next)
    }

    /** What playing the whole [page] plays: all its songs, or those of an artist's albums. */
    suspend fun everySong(page: OwnPage): List<SourceSong> {
        if (page.key.kind == ItemKind.Artist) {
            val source = source(page.key)
            return page.albums.take(MAX_ALBUMS).chunked(AT_ONCE).flatMap { some ->
                coroutineScope { some.map { async { source.album(it.key).songs } }.awaitAll().flatten() }
            }
        }
        var all = page
        while (all.next != null && all.songs.size < MAX_SONGS) all = more(all)
        return all.songs
    }

    /** What every source finds, each in its own order. A source that fails is left out: the others still answer. */
    suspend fun search(sources: List<MusicSource>, query: String): SearchHits = coroutineScope {
        val hits = sources.map(::shown).map { source -> async { answerOrNull { source.search(query) } } }.awaitAll().filterNotNull()
        SearchHits(hits.flatMap { it.songs }, hits.flatMap { it.albums }, hits.flatMap { it.artists })
    }

    /** The rows for Home: only what a source can sort by, and none for a source that fails. */
    suspend fun shelves(sources: List<MusicSource>): List<OwnShelf> = coroutineScope {
        sources.map(::shown).flatMap { source ->
            SHELVES.filter { it in source.albumOrders }.map { order ->
                async { answerOrNull { OwnShelf(source.info.name, order, source.albums(order, Page(limit = SHELF)).items.take(SHELF)) } }
            }
        }.awaitAll().filterNotNull().filter { it.albums.isNotEmpty() }
    }

    private fun shown(source: MusicSource) = view?.of(source) ?: source

    private suspend fun source(key: SourceKey) = sourceOf(key)?.let(::shown)
        ?: throw SourceException(Problem.Login, "This source was removed, or needs you to sign in again")

    private suspend fun songs(source: MusicSource, key: SourceKey, page: Page): Listing<SourceSong> =
        (if (key.kind == ItemKind.Genre) source.genres?.songs(key, page) else source.playlists?.songs(key, page)) ?: throw gone()

    private fun gone() = SourceException(Problem.NotFound, "That isn't there any more")

    private fun whole(all: List<OwnItem>, page: Page): Listing<OwnItem> = Listing.whole(all, page)

    private suspend fun <T> answerOrNull(ask: suspend () -> T): T? = try {
        ask()
    } catch (_: SourceException) {
        null
    }

    private companion object {
        val SHELVES = listOf(AlbumOrder.Newest, AlbumOrder.MostPlayed)
        const val PAGE = 200
        const val SHELF = 20
        const val AT_ONCE = 4
        const val MAX_ALBUMS = 60
        const val MAX_SONGS = 2_000
    }
}
