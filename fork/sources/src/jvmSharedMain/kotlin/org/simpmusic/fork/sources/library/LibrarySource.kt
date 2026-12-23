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
package org.simpmusic.fork.sources.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.simpmusic.fork.sources.Genres
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.AlbumPage
import org.simpmusic.fork.sources.model.ArtistPage
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import org.simpmusic.fork.sources.notFound
import org.simpmusic.fork.sources.notSupported

/** The browsing half of a source whose whole library is in memory. */
internal abstract class LibrarySource : MusicSource {
    protected abstract suspend fun library(): SongLibrary

    /** Sorting and searching tens of thousands of songs takes too long for the main thread. */
    private suspend fun <T> browse(ask: (SongLibrary) -> T): T = library().let { withContext(Dispatchers.Default) { ask(it) } }

    override val songOrders = listOf(SongOrder.Name, SongOrder.Newest, SongOrder.Random)
    override val albumOrders = listOf(AlbumOrder.Name, AlbumOrder.Artist, AlbumOrder.Newest, AlbumOrder.Random)

    override suspend fun songs(order: SongOrder, page: Page): Listing<SourceSong> {
        if (order !in songOrders) throw notSupported("order $order")
        return browse { Listing.cut(it.songs(order), page) }.onceIf(order == SongOrder.Random)
    }

    override suspend fun albums(order: AlbumOrder, page: Page): Listing<SourceAlbum> {
        if (order !in albumOrders) throw notSupported("order $order")
        return browse { Listing.cut(it.albums(order), page) }.onceIf(order == AlbumOrder.Random)
    }

    override suspend fun artists(page: Page): Listing<SourceArtist> = browse { Listing.cut(it.artists, page) }

    override suspend fun song(key: SourceKey): SourceSong = browse { it.song(key) } ?: throw notFound("song")

    override suspend fun album(key: SourceKey): AlbumPage = browse { it.album(key) } ?: throw notFound("album")

    override suspend fun artist(key: SourceKey): ArtistPage = browse { it.artist(key) } ?: throw notFound("artist")

    override suspend fun search(query: String, page: Page): SearchHits {
        val all = browse { it.search(query) }
        return SearchHits(
            Listing.cut(all.songs, page).items,
            Listing.cut(all.albums, page).items,
            Listing.cut(all.artists, page).items,
        )
    }

    override val genres: Genres = object : Genres {
        override suspend fun all(): List<SourceGenre> = browse { it.genres }

        override suspend fun songs(genre: SourceKey, page: Page) = browse { Listing.cut(it.songsOfGenre(genre), page) }
    }
}

/** A random list is shuffled anew every time, so there is no second page of it. */
internal fun <T> Listing<T>.onceIf(random: Boolean): Listing<T> = if (random) copy(next = null) else this
