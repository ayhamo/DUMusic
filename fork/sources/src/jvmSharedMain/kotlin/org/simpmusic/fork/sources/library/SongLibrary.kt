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

import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.AlbumPage
import org.simpmusic.fork.sources.model.ArtistCredit
import org.simpmusic.fork.sources.model.ArtistPage
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong

/**
 * Albums, artists, genres and search made from a plain list of songs, for sources that only have files.
 * Never changes; a new scan makes a new one.
 */
internal class SongLibrary(private val source: String, songs: List<SourceSong>) {
    private val byName by lazy { songs.sortedByName { it.title } }
    private val byKey by lazy { songs.associateBy { it.key } }

    private val albumPages: Map<SourceKey, AlbumPage> by lazy {
        byName.filter { it.albumKey != null }.groupBy { it.albumKey!! }.mapValues { (key, songs) -> albumPage(key, songs) }
    }
    private val albumsByName by lazy { albumPages.values.map { it.album }.sortedByName { it.name } }

    private val artistPages: Map<SourceKey, ArtistPage> by lazy { makeArtistPages() }

    val artists: List<SourceArtist> by lazy { artistPages.values.map { it.artist }.sortedByName { it.name } }

    private val songsByGenre: Map<SourceKey, Pair<String, List<SourceSong>>> by lazy {
        byName.flatMap { song -> song.genres.map { it to song } }
            .groupBy { (genre, _) -> SourceKey(source, ItemKind.Genre, genre.folded().ifEmpty { genre }) }
            .mapValues { (_, rows) -> rows.first().first to rows.map { it.second }.distinct() }
    }
    val genres: List<SourceGenre> by lazy {
        songsByGenre.map { (key, value) -> SourceGenre(key, value.first, value.second.size) }.sortedByName { it.name }
    }

    private val searchTexts by lazy { byName.associateWith { it.searchText() } }

    fun songs(order: SongOrder): List<SourceSong> = when (order) {
        SongOrder.Newest -> byName.sortedByDescending { it.addedAtMs ?: 0 }
        SongOrder.Random -> byName.shuffled()
        else -> byName
    }

    fun albums(order: AlbumOrder): List<SourceAlbum> = when (order) {
        AlbumOrder.Artist -> albumsByName.sortedByName { it.artists.firstOrNull()?.name.orEmpty() }
        AlbumOrder.Newest -> albumsByName.sortedByDescending { it.addedAtMs ?: 0 }
        AlbumOrder.Random -> albumsByName.shuffled()
        else -> albumsByName
    }

    fun song(key: SourceKey): SourceSong? = byKey[key]

    fun album(key: SourceKey): AlbumPage? = albumPages[key]

    fun artist(key: SourceKey): ArtistPage? = artistPages[key]

    fun songsOfGenre(key: SourceKey): List<SourceSong> = songsByGenre[key]?.second.orEmpty()

    /** Everything that has every word of [query] somewhere; what starts with it comes first. */
    fun search(query: String): SearchHits {
        val whole = query.folded()
        val words = whole.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return SearchHits()
        fun <T> List<T>.matching(name: (T) -> String, text: (T) -> String) =
            filter { row -> text(row).let { text -> words.all { it in text } } }
                .sortedBy { row -> if (name(row).folded().startsWith(whole)) 0 else 1 }
        return SearchHits(
            songs = byName.matching({ it.title }, { searchTexts.getValue(it) }),
            albums = albumsByName.matching({ it.name }, { album -> "${album.name} ${album.artists.joinToString(" ") { it.name }}".folded() }),
            artists = artists.matching({ it.name }, { it.name.folded() }),
        )
    }

    private fun SourceSong.searchText() =
        (listOf(title, album.orEmpty(), albumArtist.orEmpty()) + artists.map { it.name }).joinToString(" ").folded()

    private fun albumPage(key: SourceKey, songs: List<SourceSong>): AlbumPage {
        val ordered = songs.sortedWith(compareBy({ it.disc ?: 1 }, { it.track ?: Int.MAX_VALUE }))
        val album = SourceAlbum(
            key = key,
            name = ordered.first().album.orEmpty(),
            artists = albumArtists(ordered),
            year = ordered.mapNotNull { it.year }.minOrNull(),
            songCount = ordered.size,
            cover = ordered.firstNotNullOfOrNull { it.cover },
            addedAtMs = ordered.mapNotNull { it.addedAtMs }.maxOrNull(),
        )
        return AlbumPage(album, ordered)
    }

    /** The tagged album artist, else the one artist of every song; an unmarked mix of artists has none. */
    private fun albumArtists(songs: List<SourceSong>): List<ArtistCredit> {
        songs.firstNotNullOfOrNull { it.albumArtist }?.let { name ->
            // A server's artists have ids of its own, which the songs credit.
            return listOf(songs.flatMap { it.artists }.find { it.key != null && it.name == name } ?: credit(source, name))
        }
        return songs.map { song -> song.artists.firstOrNull() }.distinct().singleOrNull()?.let(::listOf).orEmpty()
    }

    /** Everyone credited on a song or album, with the albums they are on. */
    private fun makeArtistPages(): Map<SourceKey, ArtistPage> {
        val names = LinkedHashMap<SourceKey, String>()
        val albums = HashMap<SourceKey, LinkedHashSet<SourceAlbum>>()
        for (song in byName) {
            val album = song.albumKey?.let { albumPages[it]?.album }
            for (credit in song.artists + album?.artists.orEmpty()) {
                val key = credit.key ?: continue
                names.putIfAbsent(key, credit.name)
                val own = albums.getOrPut(key) { LinkedHashSet() }
                if (album != null) own += album
            }
        }
        return names.mapValues { (key, name) ->
            val own = albums[key].orEmpty().sortedWith(compareByDescending<SourceAlbum> { it.year ?: 0 }.thenBy { it.name.folded() })
            ArtistPage(SourceArtist(key, name, own.size, own.firstNotNullOfOrNull { it.cover }), own)
        }
    }

    /** Folds each name once and not at every comparison. */
    private inline fun <T> List<T>.sortedByName(name: (T) -> String): List<T> =
        map { name(it).folded() to it }.sortedBy { it.first }.map { it.second }

    companion object {
        /** An artist who is only known by name; the same name in any spelling of case or accents is the same artist. */
        fun credit(source: String, name: String) =
            ArtistCredit(name, SourceKey(source, ItemKind.Artist, name.folded().ifEmpty { name }))

        /** Albums have no id in files. [owner] is the album artist, or the folder when there is none, which keeps two "Greatest Hits" apart. */
        fun albumKey(source: String, album: String, owner: String) =
            SourceKey(source, ItemKind.Album, "${owner.folded()}/${album.folded()}")
    }
}
