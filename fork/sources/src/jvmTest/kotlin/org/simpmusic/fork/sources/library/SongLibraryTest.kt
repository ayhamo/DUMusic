/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.library

import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

class SongLibraryTest {
    private fun song(
        title: String,
        artist: String,
        album: String? = null,
        albumArtist: String? = null,
        folder: String = "m",
        track: Int? = null,
        disc: Int? = null,
        genre: String? = null,
        added: Long = 0,
    ) = SourceSong(
        key = SourceKey("s", ItemKind.Song, "$folder/$title"),
        title = title,
        artists = listOf(SongLibrary.credit("s", artist)),
        album = album,
        albumKey = album?.let { SongLibrary.albumKey("s", it, albumArtist ?: folder) },
        albumArtist = albumArtist,
        track = track,
        disc = disc,
        genres = listOfNotNull(genre),
        addedAtMs = added,
    )

    private fun library(vararg songs: SourceSong) = SongLibrary("s", songs.toList())

    @Test
    fun `an album has its songs by disc and track`() {
        val library = library(
            song("c", "A", "X", track = 1, disc = 2),
            song("b", "A", "X", track = 2),
            song("a", "A", "X", track = 1),
        )
        val album = library.albums(AlbumOrder.Name).single()
        assertEquals(listOf("a", "b", "c"), library.album(album.key)!!.songs.map { it.title })
        assertEquals("A", album.artists.single().name)
    }

    @Test
    fun `two albums called the same stay two`() {
        val library = library(song("a", "Queen", "Greatest Hits", "Queen"), song("b", "ABBA", "Greatest Hits", folder = "abba"))
        assertEquals(2, library.albums(AlbumOrder.Name).size)
    }

    @Test
    fun `a mix without an album artist has none`() {
        val library = library(song("a", "A", "Mix"), song("b", "B", "Mix"))
        assertEquals(emptyList(), library.albums(AlbumOrder.Name).single().artists)
        assertEquals(1, library.artists.first().albumCount)
    }

    @Test
    fun `an artist is one in any spelling`() {
        val library = library(song("a", "Beyoncé"), song("b", "BEYONCE"), song("c", "Björk"))
        assertEquals(2, library.artists.size)
    }

    @Test
    fun `names that only have signs are still names`() {
        assertNotEquals(SongLibrary.credit("s", "!!!").key, SongLibrary.credit("s", "???").key)
        library(song("a", " ̈", genre = " ̈")).run { artists; genres }
    }

    @Test
    fun `search ignores accents, needs every word and puts beginnings first`() {
        val library = library(song("My Halo", "X"), song("Halo", "Beyoncé", "I Am"), song("Hello", "Adele"))
        assertEquals(listOf("Halo", "My Halo"), library.search("halo").songs.map { it.title })
        assertEquals(listOf("Halo"), library.search("BEYONCE halo").songs.map { it.title })
        assertEquals("Beyoncé", library.search("beyon").artists.single().name)
        assertEquals("I Am", library.search("i am").albums.single().name)
        assertEquals(emptyList(), library.search("  ").songs)
    }

    @Test
    fun `what begins with the words comes first, each part by name`() {
        val hits = library(*listOf("B A", "A2", "1 A", "A1").map { song(it, it, it) }.toTypedArray()).search("a")
        val sorted = listOf("A1", "A2", "1 A", "B A")
        assertEquals(sorted, hits.songs.map { it.title })
        assertEquals(sorted, hits.albums.map { it.name })
        assertEquals(sorted, hits.artists.map { it.name })
    }

    @Test
    fun `genres and newest`() {
        val library = library(song("a", "A", genre = "Rock", added = 1), song("b", "A", genre = "rock", added = 2))
        assertEquals(2, library.genres.single().songCount)
        assertEquals(2, library.songsOfGenre(library.genres.single().key).size)
        assertEquals("b", library.songs(SongOrder.Newest).first().title)
    }
}
