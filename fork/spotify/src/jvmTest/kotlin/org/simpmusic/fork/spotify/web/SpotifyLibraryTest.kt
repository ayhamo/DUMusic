/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.web

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotify.MockSpotify
import org.simpmusic.fork.spotify.MockSpotify.Reply
import org.simpmusic.fork.spotify.TestTime
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.http.SpotifyHttp
import org.simpmusic.fork.spotify.match.MatchedPlaylist
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.TestMatchStore
import org.simpmusic.fork.spotify.match.TestSearch
import org.simpmusic.fork.spotify.match.youtubeSong
import org.simpmusic.fork.spotify.model.SpotifyPlaylist
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SpotifyLibraryTest {
    private val clock = TestTime()
    private val server = MockSpotify(::answer)
    private val http = SpotifyHttp(time = clock.time)

    private val signIn = object : WebSignIn {
        var logins = 0
        var login: WebToken? = null
        var signedIn = true

        override suspend fun savedLogin() = login

        override suspend fun newLogin() = if (signedIn) WebToken("login-${++logins}", clock.nowMs + 3_600_000).also { login = it } else null

        override suspend fun savedClient(): WebToken? = null

        override suspend fun newClient() = WebToken("client", clock.nowMs + 3_600_000)
    }
    private val player = WebPlayer(http, signIn, clock.time, server.url + "/query", server.url + "/v1")
    private val library = SpotifyLibrary(player, clock.time.pause)

    /** How often the second page of the playlist "long" comes empty. */
    private var empty = 0

    private fun playlist(body: String) = when {
        "playlist:long" !in body -> PLAYLIST
        Regex("\"offset\":0\\b") in body -> PLAYLIST.replace("\"totalCount\":3", "\"totalCount\":4")
        empty-- > 0 -> """{"data":{"playlistV2":{"content":{"totalCount":4,"items":[]}}}}"""
        else -> """{"data":{"playlistV2":{"content":{"totalCount":4,"items":[{"itemV2":{"data":{${song("d", "Delta")}}}}]}}}}"""
    }

    private var shelf = Reply(429, "{}", mapOf("Retry-After" to "600"))

    private fun answer(request: MockSpotify.Request): Reply = when {
        request.path.startsWith("/v1/browse") -> shelf
        "libraryV3" in request.body -> Reply(200, LIBRARY)
        "fetchLibraryTracks" in request.body -> Reply(200, likedPage(request.body))
        "fetchPlaylist" in request.body -> Reply(200, playlist(request.body))
        else -> Reply(400)
    }

    @AfterTest
    fun close() {
        http.close()
        server.close()
    }

    @Test
    fun `liked songs come first, folders and other things are left out`(): Unit = runBlocking {
        val playlists = library.playlists()
        assertEquals(listOf("liked", "road", "daily"), playlists.map { it.id })
        assertEquals("https://large", playlists[1].imageUrl)
        assertEquals("Someone", playlists[1].ownerName)
        assertEquals("client", server.requests.single().headers["client-token"])
    }

    @Test
    fun `pages are counted by their rows, not by the songs in them`(): Unit = runBlocking {
        val pages = library.songs(SpotifyPlaylist.LIKED_SONGS).toList()
        assertEquals(listOf(listOf("Alpha"), listOf("Beta")), pages.map { page -> page.map { it.title } })
        assertEquals("spotify:track:a", pages[0][0].uri)
        assertEquals(200_000, pages[0][0].durationMs)
    }

    @Test
    fun `an empty page in the middle is asked for again`(): Unit = runBlocking {
        empty = 3
        var cut: SpotifyException.CutShort? = null
        assertEquals(listOf("Alpha", "Gamma", "Delta"), library.songs("long") { cut = it }.toList().flatten().map { it.title })
        assertEquals(listOf(500L, 1_000L, 2_000L), clock.waits.takeLast(3))
        assertNull(cut)
    }

    @Test
    fun `a list that stays cut short shows what came and then says so`(): Unit = runBlocking {
        empty = 99
        val matcher = SongMatcher(TestMatchStore(), TestSearch(youtubeSong("va", "Alpha")), clock.time)
        val shown = ArrayList<List<String>>()
        assertFailsWith<SpotifyException.CutShort> {
            MatchedPlaylist(library, matcher).open("long").collect { rows -> shown += rows.map { it.song.title } }
        }
        assertEquals(listOf("Alpha", "Gamma"), shown.last())
    }

    @Test
    fun `a refused token is replaced once`(): Unit = runBlocking {
        server.once(401)
        library.playlists()
        assertEquals(listOf("login-1", "login-2"), server.requests.map { it.login })
    }

    @Test
    fun `signed out is said so without asking Spotify`(): Unit = runBlocking {
        signIn.signedIn = false
        assertFailsWith<SpotifyException.NotSignedIn> { library.playlists() }
        assertEquals(0, server.requests.size)
    }

    @Test
    fun `an outdated query is an error and not an empty playlist`(): Unit = runBlocking {
        server.once(200, """{"errors":[{"message":"PersistedQueryNotFound"}]}""")
        assertFailsWith<SpotifyException.UnknownAnswer> { library.songs("road").toList() }
    }

    @Test
    fun `mixes come from the shelf and the library, and one source is enough`(): Unit = runBlocking {
        val mixes = MadeForYou(player, library)
        assertEquals(listOf("daily"), mixes.mixes().map { it.id })

        clock.nowMs += 600_000
        shelf = Reply(200, """{"playlists":{"items":[null,{"id":"weekly","name":"Discover Weekly","owner":{"id":"spotify","display_name":"Spotify"},"images":[{"url":"x"}]},{"id":"daily","name":"Daily Mix 1"}]}}""")
        assertEquals(listOf("weekly", "daily"), mixes.mixes().map { it.id })
    }

    @Test
    fun `an opened playlist shows its songs first and then their matches`(): Unit = runBlocking {
        val matcher = SongMatcher(TestMatchStore(), TestSearch(youtubeSong("va", "Alpha")), clock.time)
        val shown = MatchedPlaylist(library, matcher).open("road").toList()
        assertEquals(listOf("Alpha", "Gamma"), shown.first().map { it.song.title })
        assertNull(shown.first().first().match?.song)
        assertEquals(listOf("va", null), shown.last().map { it.match?.song?.videoId })
        // Opened again: known at once.
        assertEquals("va", MatchedPlaylist(library, matcher).open("road").toList().first().first().match?.song?.videoId)
    }

    private companion object {
        val LIBRARY = """{"data":{"me":{"libraryV3":{"totalCount":3,"items":[
            {"item":{"__typename":"PlaylistResponseWrapper","_uri":"spotify:playlist:road","data":{"__typename":"Playlist","name":"Road",
              "ownerV2":{"data":{"name":"Someone","uri":"spotify:user:me"}},
              "images":{"items":[{"sources":[{"url":"https://small","width":60},{"url":"https://large","width":640},{"url":"https://mid","width":300}]}]}}}},
            {"item":{"__typename":"PseudoPlaylistResponseWrapper","_uri":"spotify:collection:tracks","data":{"__typename":"PseudoPlaylist","name":"Liked Songs"}}},
            {"item":{"__typename":"PlaylistResponseWrapper","_uri":"spotify:playlist:daily","data":{"__typename":"Playlist","name":"Daily Mix 1",
              "ownerV2":{"data":{"name":"Spotify"}}}}}]}}}}"""

        fun song(id: String, name: String) =
            """"name":"$name","artists":{"items":[{"profile":{"name":"Artist"}}]},"albumOfTrack":{"name":"Album"},"trackDuration":{"totalMilliseconds":200000},"uri":"spotify:track:$id""""

        val PLAYLIST = """{"data":{"playlistV2":{"content":{"totalCount":3,"items":[
            {"itemV2":{"data":{${song("a", "Alpha")}}}},{"itemV2":{"data":{"name":"Episode","uri":"spotify:episode:e"}}},{"itemV2":{"data":{${song("g", "Gamma")}}}}]}}}}"""

        /** Two rows per page; the second row of the first page is a local file. */
        fun likedPage(body: String): String {
            val rows = if (Regex("\"offset\":0\\b") in body) {
                """{"track":{"_uri":"spotify:track:a","data":{${song("a", "Alpha")}}}},{"track":{"_uri":"spotify:local:x","data":{"name":"Mine"}}}"""
            } else {
                check("\"offset\":2" in body) { body }
                """{"track":{"_uri":"spotify:track:b","data":{${song("b", "Beta")}}}}"""
            }
            return """{"data":{"me":{"library":{"tracks":{"totalCount":3,"items":[$rows]}}}}}"""
        }
    }
}
