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

import com.maxrave.common.fork.isOwnSong
import com.maxrave.domain.extension.isSong
import com.maxrave.domain.extension.toGenericMediaItem
import com.maxrave.domain.utils.toSongEntity
import com.maxrave.domain.utils.toTrack
import org.simpmusic.fork.sources.model.ArtistCredit
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnTracksTest {
    private val cover = SourceKey("test", ItemKind.Cover, "a/b c=w1-h1?.jpg")
    private val song = SourceSong(SourceKey("test", ItemKind.Song, "Ä/1.flac"), "One", durationMs = 61_700, cover = cover)

    @Test
    fun aSongStaysASongThroughQueueAndDatabase() {
        val track = song.toTrack()
        val again = track.toSongEntity().toTrack()
        for (each in listOf(track, again)) {
            assertTrue(isOwnSong(each.videoId))
            assertTrue(each.toGenericMediaItem().isSong())
            assertEquals(cover, ownCoverOf(each.thumbnails?.last()?.url))
        }
        assertTrue(track.toSongEntity().toGenericMediaItem().isSong())
        assertEquals("1:02", track.duration)
    }

    @Test
    fun theAppsPictureResizingLeavesCoversAlone() {
        val address = ownCoverText(cover, song.key)
        assertEquals(address, Regex("=w\\d+-h\\d+").replace(address, "=w544-h544"))
    }

    @Test
    fun withoutACoverNothingIsLoadedInstead() {
        val address = song.copy(cover = null).toTrack().thumbnails!!.last().url
        assertNull(ownCoverOf(address))
        assertTrue(address.startsWith("own:"))
    }

    @Test
    fun artistsWithAndWithoutAPage() {
        val artist = SourceKey("test", ItemKind.Artist, "x")
        val entity = song.copy(artists = listOf(ArtistCredit("A", artist), ArtistCredit("B"))).toTrack().toSongEntity()
        assertEquals(listOf("A", "B"), entity.artistName)
        assertEquals(listOf(artist.toString(), ""), entity.artistId)
    }

    @Test
    fun longSongsShowHours() = assertEquals("1:00:05", clock(3605))
}
