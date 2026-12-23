/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.error.SubsonicException
import org.simpmusic.fork.subsonic.model.ArtistRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BrowsingApiTest : SubsonicServerTest() {
    @Test
    fun artists() {
        val artists = asked("getArtists", answer = "artists") { browsing.artists() }
        assertEquals(listOf("Daft Punk", "Dua Lipa", "Pharrell Williams"), artists.map { it.name })
        assertEquals("ar-ar1_0", artists.first().coverArt)
    }

    @Test
    fun artist() {
        val artist = asked("getArtist", "id" to "ar1", answer = "artist") { browsing.artist("ar1") }
        assertEquals("Daft Punk", artist.name)
        assertEquals(listOf("Random Access Memories" to 2013, "Discovery" to 2001), artist.albums.map { it.name to it.year })
    }

    @Test
    fun album() {
        val album = asked("getAlbum", "id" to "al1", answer = "album") { browsing.album("al1") }
        assertEquals("Random Access Memories", album.name)
        assertEquals("2013-05-17", album.released)
        assertEquals(listOf("s1", "s2"), album.songs.map { it.id })
    }

    @Test
    fun song() {
        val song = asked("getSong", "id" to "s1", answer = "song") { browsing.song("s1") }
        assertEquals("Get Lucky", song.title)
        assertEquals(listOf(ArtistRef("ar1", "Daft Punk"), ArtistRef("ar2", "Pharrell Williams")), song.artists)
        assertEquals(listOf(955, 16, 44_100), listOf(song.bitRate, song.bitDepth, song.samplingRate))
        assertEquals(32_911_342L, song.size)
        assertEquals(-6.4, song.replayGain?.gain)
        assertEquals(12L, song.playCount)
        assertEquals(5, song.userRating)
        assertTrue(song.isStarred)
        assertNull(song.comment, "an empty text is none")
    }

    @Test
    fun genres() {
        val genres = asked("getGenres", answer = "genres") { browsing.genres() }
        assertEquals(listOf("Electronic" to 120, "R&B" to 7), genres.map { it.name to it.songCount })
    }

    @Test
    fun songsByGenre() {
        val songs = asked("getSongsByGenre", "genre" to "R&B", "count" to "30", "offset" to "60", answer = "songs_by_genre") {
            browsing.songsByGenre("R&B", Page(30, offset = 60))
        }
        assertEquals(2, songs.size)
    }

    @Test
    fun randomSongs() {
        val songs = asked("getRandomSongs", "size" to "10", answer = "random_songs") { browsing.randomSongs(10) }
        assertEquals(listOf("s2"), songs.map { it.id })
    }

    @Test
    fun `a song the server doesn't have`() {
        server.fail(70, "Song not found")
        assertEquals("Song not found", failure<SubsonicException.NotFound> { client.browsing.song("gone") }.message)
    }
}
