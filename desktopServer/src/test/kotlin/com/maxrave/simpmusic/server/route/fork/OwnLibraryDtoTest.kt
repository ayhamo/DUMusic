/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.route.fork

import com.maxrave.simpmusic.server.route.page.FoundSongDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.simpmusic.fork.ownmusic.OwnItem
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceGenre
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceStation

class OwnLibraryDtoTest {
    @Test
    fun onlySourcesHaveANameAndSpotifyIsShownWhenItsMixesAre() {
        val parts = homeParts("spotify,youtube", mapOf("nas-1" to "NAS"), spotify = false)
        assertEquals(
            listOf(HomePartDto("spotify", null, false), HomePartDto("nas-1", "NAS", true), HomePartDto("youtube", null, true)),
            parts,
        )
        assertEquals(true, homeParts("", emptyMap(), spotify = true).last().shown)
    }

    @Test
    fun aStationIsASongOfItsSourceAndAGenreIsNone() {
        val station = OwnItem.Station(SourceStation(SourceKey("nas-1", ItemKind.Radio, "1"), "Jazz FM", "http://example.org"))
        val row = station.toFound("NAS") as FoundSongDto
        assertEquals("own:radio:nas-1:1" to "NAS", row.track.videoId to row.track.artists?.single()?.name)
        assertNull(OwnItem.Genre(SourceGenre(SourceKey("nas-1", ItemKind.Genre, "1"), "Jazz")).toFound())
    }
}
