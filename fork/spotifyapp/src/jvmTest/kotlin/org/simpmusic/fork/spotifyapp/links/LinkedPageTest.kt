/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.links

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkedPageTest {
    @Test
    fun `Spotify's rows keep a comma that belongs to a name`() {
        val page = readSpotifyPage(
            """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{"type":"playlist","title":"Mix","subtitle":"Me",
            "trackList":[{"uri":"spotify:track:1","title":"Song","subtitle":"Tyler, The Creator,\u00a0Kali Uchis","duration":1000,"isExplicit":true},
            {"uri":"spotify:episode:2","title":"Talk","subtitle":"Show","duration":1000}]}}}}}}</script>""",
        )!!
        val song = page.songs.single()
        assertEquals(listOf("Tyler, The Creator", "Kali Uchis"), song.artists)
        assertEquals(1000, song.durationMs)
        assertTrue(song.explicit)
        assertTrue(page.complete)
    }

    @Test
    fun `Apple's lookup of an album and of nothing`() {
        val page = readAppleLookup(
            """

            {"resultCount":2,"results":[
            {"wrapperType":"collection","collectionType":"Album","artistName":"Nirvana","collectionName":"Nevermind"},
            {"wrapperType":"track","kind":"song","trackId":5,"artistName":"Nirvana","collectionName":"Nevermind","trackName":"Lithium",
            "trackTimeMillis":257053,"trackExplicitness":"notExplicit","artworkUrl100":"https://a/100x100bb.jpg"}]}
            """,
        )!!
        assertEquals("Nevermind", page.name)
        assertEquals(listOf("Nirvana"), page.artists)
        val song = page.songs.single()
        assertEquals("Lithium", song.title)
        assertEquals("https://a/300x300bb.jpg", song.imageUrl)
        assertFalse(song.explicit)
        assertNull(readAppleLookup("""{"resultCount":0,"results":[]}"""))
    }

    @Test
    fun `an Apple Music playlist says how many songs it has`() {
        fun page(count: Int) = readApplePlaylist(
            """<script id=schema:music-playlist type="application/ld+json">{"name":"Pop","numTracks":$count}</script>
            <script type="application/json" id="serialized-server-data">{"data":[{"data":{"sections":[
            {"itemKind":"containerDetailHeaderLockup","items":[{"title":"A-List Pop"}]},
            {"itemKind":"trackLockup","items":[{"title":"Santa Tell Me","duration":204093,"showExplicitBadge":false,"artistName":"Ariana Grande",
            "subtitleLinks":[{"title":"Ariana Grande"}],"tertiaryLinks":[{"title":"Santa Tell Me - Single"}],
            "contentDescriptor":{"identifiers":{"storeAdamID":"1544161236"}},
            "artwork":{"dictionary":{"url":"https://a/{w}x{h}bb.{f}"}}}]}]}}]}</script>""",
        )
        val song = page(1).songs.single()
        assertEquals("A-List Pop", page(1).name)
        assertEquals(listOf("Ariana Grande"), song.artists)
        assertEquals("https://a/300x300bb.jpg", song.imageUrl)
        assertTrue(page(1).complete)
        assertFalse(page(2).complete)
    }
}
