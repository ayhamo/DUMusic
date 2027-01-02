/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.links

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.YouTubeAlbum
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotify.model.YouTubeSong
import org.simpmusic.fork.spotifyapp.Found
import org.simpmusic.fork.spotifyapp.LinkTarget
import org.simpmusic.fork.spotifyapp.SpotifyTrouble
import org.simpmusic.fork.spotifyapp.readMusicLink
import org.simpmusic.fork.spotifyapp.store.SavedMatches
import org.simpmusic.fork.spotifyapp.withDatabase
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PublicLinksTest {
    private val id = "4uLU6hMCjMI75M1A2tKUQC"
    private val web = HashMap<String, String>()
    private val found = ArrayList<YouTubeSong>()
    private var albums = listOf<YouTubeAlbum>()
    private var artists = listOf<YouTubeArtist>()
    private var signedIn: Flow<List<SpotifySong>>? = null

    private fun withLinks(test: suspend (PublicLinks) -> Unit) = withDatabase { database, _ ->
        val search = object : PageSearch {
            override suspend fun albums(query: String) = this@PublicLinksTest.albums

            override suspend fun artists(query: String) = this@PublicLinksTest.artists
        }
        val pages = PublicPages { address -> web[address]?.let { Answer(200, body = it) } ?: Answer(404) }
        test(PublicLinks(pages, SongMatcher(SavedMatches(database), YouTubeSearch { found }), search) { _, _ -> signedIn })
    }

    private fun link(path: String) = readMusicLink("https://open.spotify.com/$path/$id")!!

    private fun spotify(kind: String, entity: String) {
        web["https://open.spotify.com/embed/$kind/$id"] =
            """<html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":$entity}}}}}</script></html>"""
    }

    private fun row(title: String, artists: String) =
        """{"uri":"spotify:track:$title","title":"$title","subtitle":"$artists","duration":200000,"isExplicit":false}"""

    private fun song(id: String, title: String, artist: String, seconds: Int = 200) =
        YouTubeSong(id, title, listOf(YouTubeArtist(artist, "channel-$id")), seconds * 1000L)

    @Test
    fun `a song plays when it is surely the same and is shown when it is a guess`() = withLinks { links ->
        spotify("track", """{"type":"track","title":"Alpha","uri":"spotify:track:$id","artists":[{"name":"Artist"}],"duration":200000}""")
        assertEquals(LinkTarget.NotFound("Alpha – Artist"), links.open(link("track")))
        found += song("other", "Beta", "Artist")
        spotify("track", """{"type":"track","title":"Beta","uri":"spotify:track:$id","artists":[{"name":"Artist"}],"duration":200000}""")
        assertEquals(LinkTarget.Song("other"), links.open(link("track")))
        spotify("track", """{"type":"track","title":"Beta - Live","uri":"spotify:track:$id","artists":[{"name":"Artist"}],"duration":300000}""")
        assertEquals(LinkTarget.Songs(link("track"), "Beta - Live"), links.open(link("track")))
        assertEquals(Found.Guess, links.songs(link("track")).toList().last().rows.single().found)
    }

    @Test
    fun `an album opens or is shown song by song`() = withLinks { links ->
        spotify("album", """{"type":"album","title":"Record","subtitle":"Artist","trackList":[${row("Alpha", "Artist")}]}""")
        albums = listOf(YouTubeAlbum("wrong", "Record", listOf("Somebody")), YouTubeAlbum("right", "Record", listOf("Artist")))
        assertEquals(LinkTarget.Album("right"), links.open(link("album")))
        albums = albums.take(1)
        assertEquals(LinkTarget.Songs(link("album"), "Record"), links.open(link("album")))
    }

    @Test
    fun `an artist is found through a song of theirs`() = withLinks { links ->
        spotify("artist", """{"type":"artist","title":"Artist","subtitle":"Top tracks","trackList":[${row("Alpha", "Artist")}]}""")
        artists = listOf(YouTubeArtist("Artist", "one"), YouTubeArtist("Artist", "two"))
        assertEquals(LinkTarget.NotFound("Artist"), links.open(link("artist")))
    }

    @Test
    fun `of two artists with one name the one with the song is taken`() = withLinks { links ->
        spotify("artist", """{"type":"artist","title":"Artist","subtitle":"Top tracks","trackList":[${row("Alpha", "Artist")}]}""")
        artists = listOf(YouTubeArtist("Artist", "one"), YouTubeArtist("Artist", "two"))
        found += song("a", "Alpha", "Artist")
        assertEquals(LinkTarget.Artist("channel-a"), links.open(link("artist")))
    }

    @Test
    fun `a playlist says when it was cut, and a sign-in reads all of it`() = withLinks { links ->
        found += song("a", "Alpha", "Artist")
        spotify("playlist", """{"type":"playlist","title":"Mix","subtitle":"Me","trackList":[${List(100) { row("Alpha", "Artist") }.joinToString()}]}""")
        assertEquals(LinkTarget.Songs(link("playlist"), "Mix"), links.open(link("playlist")))
        val cut = links.songs(link("playlist")).toList().last()
        assertEquals(100, cut.rows.size)
        assertFalse(cut.complete)

        signedIn = flowOf(listOf(SpotifySong("spotify:track:1", "Alpha", listOf("Artist"), durationMs = 200_000)))
        val whole = links.songs(link("playlist")).toList().last()
        assertEquals(1, whole.rows.size)
        assertTrue(whole.complete)

        signedIn = flow { throw IOException("offline") }
        assertEquals(100, links.songs(link("playlist")).toList().last().rows.size)
    }

    @Test
    fun `links to nothing, to other pages and without an answer`() = withLinks { links ->
        assertEquals(LinkTarget.Missing, links.open(link("track")))
        web["https://open.spotify.com/embed/track/$id"] = """<script id="__NEXT_DATA__">{"props":{"pageProps":{"status":404}}}</script>"""
        assertEquals(LinkTarget.Missing, links.open(link("track")))
        assertEquals(LinkTarget.Unsupported, links.open(readMusicLink("https://open.spotify.com/show/$id")!!))
        web["https://open.spotify.com/embed/track/$id"] = "<html>something new</html>"
        assertEquals(SpotifyTrouble.Kind.Other, assertFailsWith<SpotifyTrouble> { links.open(link("track")) }.kind)
    }
}
