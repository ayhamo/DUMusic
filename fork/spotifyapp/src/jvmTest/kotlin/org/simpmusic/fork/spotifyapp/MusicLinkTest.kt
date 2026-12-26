/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MusicLinkTest {
    private val id = "4uLU6hMCjMI75M1A2tKUQC"

    private fun read(text: String) = readMusicLink(text)?.let { "${it.kind} ${it.address}" }

    @Test
    fun `Spotify links lose what the sender's app added`() {
        assertEquals("Song https://open.spotify.com/track/$id", read("https://open.spotify.com/track/$id?si=abc&utm_source=x"))
        assertEquals("Album https://open.spotify.com/album/$id", read("https://open.spotify.com/intl-de/album/$id"))
        assertEquals("Artist https://open.spotify.com/artist/$id", read("HTTPS://Open.Spotify.com/artist/$id#top"))
        assertEquals("Playlist https://open.spotify.com/playlist/$id", read("https://open.spotify.com/user/me/playlist/$id"))
        assertEquals("Song https://open.spotify.com/track/$id", read("https://open.spotify.com/embed/track/$id"))
        assertEquals("Short https://spotify.link/AbC123", read("https://spotify.link/AbC123?x=1"))
    }

    @Test
    fun `Apple Music links with and without country and name`() {
        assertEquals("Album https://music.apple.com/de/album/1440783617", read("https://music.apple.com/de/album/nevermind/1440783617"))
        assertEquals("Song https://music.apple.com/us/song/1440783625", read("https://music.apple.com/us/album/nevermind/1440783617?uo=4&i=1440783625"))
        assertEquals("Song https://music.apple.com/us/song/1440783625", read("https://music.apple.com/us/song/lithium/1440783625"))
        assertEquals("Artist https://music.apple.com/us/artist/112018", read("https://geo.music.apple.com/artist/112018"))
        assertEquals("Playlist https://music.apple.com/us/playlist/pl.5ee8333d", read("https://music.apple.com/us/playlist/a-list-pop/pl.5ee8333d"))
        assertEquals("de", readMusicLink("https://music.apple.com/de/album/nevermind/1440783617")?.country)
    }

    @Test
    fun `a rebuilt address reads the same`() {
        listOf(
            "https://open.spotify.com/intl-de/track/$id",
            "https://spoti.fi/3xYz",
            "https://music.apple.com/us/album/nevermind/1?i=2",
            "https://music.apple.com/fr/playlist/x/pl.u-1",
        ).forEach { text ->
            val link = readMusicLink(text)
            assertEquals(link, readMusicLink(link!!.address))
        }
    }

    @Test
    fun `the link is found in a shared text`() {
        assertEquals("Song https://open.spotify.com/track/$id", read("Listen to this:\n\"https://open.spotify.com/track/$id\". Bye"))
        assertNull(read("just words"))
        assertNull(read(""))
    }

    @Test
    fun `other sites and tricks are refused`() {
        listOf(
            "http://open.spotify.com/track/$id",
            "https://open.spotify.com.evil.example/track/$id",
            "https://evil.example/open.spotify.com/track/$id",
            "https://open.spotify.com@evil.example/track/$id",
            "https://user@open.spotify.com/track/$id",
            "https://open.spotify.com:8443/track/$id",
            "https://open.spotify.com\\.evil.example/track/$id",
            "https://evil.example/?u=https://open.spotify.com/track/$id",
            "https://music.youtube.com/watch?v=abc",
        ).forEach { assertNull(read(it), it) }
    }

    @Test
    fun `pages that aren't music and broken ids lead nowhere`() {
        listOf(
            "https://open.spotify.com/episode/$id",
            "https://open.spotify.com/track/short",
            "https://open.spotify.com/",
            "https://spotify.link/a/b",
            "https://music.apple.com/us/album/x/1%26country=de",
            "https://music.apple.com/us/station/x/ra.1",
        ).forEach { assertEquals(LinkKind.Other, readMusicLink(it)?.kind, it) }
    }
}
