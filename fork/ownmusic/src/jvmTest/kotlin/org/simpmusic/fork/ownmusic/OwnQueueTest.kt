/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import com.maxrave.common.Config
import com.maxrave.domain.mediaservice.handler.PlaylistType
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SearchHits
import org.simpmusic.fork.sources.model.SourceAlbum
import org.simpmusic.fork.sources.model.SourceArtist
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OwnQueueTest {
    private val tracks = listOf("a", "b").map { song(it).toTrack() }

    @Test
    fun onlyAnAlbumPlaysAsOne() {
        val album = ownQueue(tracks, 1, "Name", key(ItemKind.Album, "x"))!!
        assertEquals(PlaylistType.ALBUM to Config.ALBUM_CLICK, album.data.playlistType to album.click)
        assertEquals("own:album:test:x", album.data.playlistId)
        assertEquals(tracks[1], album.data.firstPlayedTrack)
        val list = ownQueue(tracks, 0, "Name", key(ItemKind.Playlist, "x"))!!
        assertEquals(PlaylistType.PLAYLIST to Config.PLAYLIST_CLICK, list.data.playlistType to list.click)
        assertNull(ownQueue(tracks, 2, "Name"))
    }

    @Test
    fun aRadioIsKnownByItsFirstSongAndGoesOnFromItsLast() {
        val radio = MixPart(listOf(song("a"), song("b")), key(ItemKind.Song, "b")).toQueue("Name")!!
        assertEquals("RDAMVMown:song:test:a", radio.data.playlistId)
        assertEquals("own:song:test:b", radio.data.continuation)
    }

    @Test
    fun aFewHitsAreOneArtistFourSongsAndTwoAlbums() {
        val hits =
            SearchHits(
                songs = List(9) { song("$it") },
                albums = List(9) { SourceAlbum(key(ItemKind.Album, "$it"), "$it") },
                artists = List(9) { SourceArtist(key(ItemKind.Artist, "$it"), "$it") },
            )
        val kinds = listOf(ItemKind.Artist) + List(4) { ItemKind.Song } + List(2) { ItemKind.Album }
        assertEquals(kinds, hits.few().map { it.key.kind })
    }
}
