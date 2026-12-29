/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.plex

import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.MockServer
import org.simpmusic.fork.sources.MockServer.Reply
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.http.forSources
import org.simpmusic.fork.sources.http.webAddress
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PlexSourceTest {
    private fun song(id: Int, more: String = "") = """{"ratingKey":"$id","type":"track","title":"Song $id","parentRatingKey":"2","parentTitle":"Al",
        "grandparentRatingKey":"3","grandparentTitle":"A","index":3,"parentIndex":1,"duration":200000,"thumb":"/library/metadata/2/thumb/1700000000",
        "viewCount":4,"lastViewedAt":1700000000,"addedAt":1690000000,"Media":[{"bitrate":900,"container":"flac",
        "Part":[{"key":"/library/parts/5/1690000000/file.flac","size":10,"container":"flac"}]}]$more}"""

    private fun answer(content: String) = Reply("""{"MediaContainer":{$content}}""")

    /** Two music libraries, with 3 songs in the first and 2 in the second, and one of films. */
    private fun plex(request: MockServer.Request): Reply = when {
        request.header("X-Plex-Token") != "t0ken" -> Reply(401)
        request.path == "/library/sections" ->
            answer(""""Directory":[{"key":"1","type":"artist"},{"key":"2","type":"movie"},{"key":"4","type":"artist"}]""")
        request.path == "/library/sections/1/all" -> part(request, listOf(1, 2, 3))
        request.path == "/library/sections/4/all" -> part(request, listOf(8, 9))
        request.path.endsWith("/genre") -> answer(""""Directory":[{"key":"77","title":"Rock"}]""")
        request.path == "/library/metadata/1" -> answer("\"Metadata\":[${song(1)}]")
        request.path == "/library/metadata/2" -> answer(""""Metadata":[{"ratingKey":2,"title":"Al","parentTitle":"A","parentRatingKey":"3"}]""")
        request.path == "/library/metadata/2/children" -> answer("\"Metadata\":[${song(1)}]")
        else -> MockServer.notFound()
    }

    private fun part(request: MockServer.Request, ids: List<Int>): Reply {
        val rows = ids.drop(request.query("X-Plex-Container-Start")!!.toInt()).take(request.query("X-Plex-Container-Size")!!.toInt())
        return answer(""""totalSize":${ids.size},"Metadata":[${rows.joinToString(",") { song(it) }}]""")
    }

    private fun withServer(answer: (MockServer.Request) -> Reply = ::plex, test: suspend (PlexSource, MockServer) -> Unit) = inTemporaryFolder { folder ->
        MockServer(answer).use { server ->
            val client = PlexClient(webAddress(server.url), "device-1", Secret("t0ken"), OkHttpClient().forSources())
            test(PlexSource(SourceInfo("px", SourceKind.Plex, "Home"), client, File(folder, "plays")), server)
        }
    }

    private fun key(kind: ItemKind, id: String) = SourceKey("px", kind, id)

    @Test
    fun `pages run through all music libraries`() = withServer { source, _ ->
        for (size in 1..6) {
            val seen = mutableListOf<String>()
            var page: Page? = Page(limit = size)
            while (page != null) source.songs(page = page).let { seen += it.items.map { it.key.item }; page = it.next }
            assertEquals(listOf("1", "2", "3", "8", "9"), seen, "pages of $size")
        }
    }

    private fun MockServer.askedForLibraries() = requests.count { it.path == "/library/sections" }

    @Test
    fun `the libraries are asked for once, and again at a check`() = withServer { source, server ->
        repeat(2) { source.songs() }
        source.albums()
        source.genres.all()
        assertEquals(5, source.search("so").songs.size)
        assertEquals(1, server.askedForLibraries())
        source.check()
        source.songs()
        assertEquals(2, server.askedForLibraries())
    }

    @Test
    fun `the libraries are asked for again when one is gone or none was there`() {
        var gone = false
        withServer({ if (gone && it.path == "/library/sections/1/all") MockServer.notFound() else plex(it) }) { source, server ->
            source.songs()
            gone = true
            assertProblem(Problem.NotFound) { source.songs() }
            gone = false
            assertEquals(5, source.songs().items.size)
            assertEquals(2, server.askedForLibraries())
        }
        withServer({ answer(""""Directory":[]""") }) { source, server ->
            repeat(2) { assertEquals(0, source.songs().items.size) }
            assertEquals(2, server.askedForLibraries())
        }
    }

    @Test
    fun `a search asks for all three lists at once`() {
        // One music library, so that each list is one request.
        val lists = MockServer.together(3) { part(it, listOf(1)) }
        withServer({ if (it.path == "/library/sections") answer(""""Directory":[{"key":"1","type":"artist"}]""") else lists(it) }) { source, server ->
            assertEquals(listOf(1, 1, 1), source.search("so").run { listOf(songs.size, albums.size, artists.size) })
            assertEquals(1, server.askedForLibraries())
        }
    }

    @Test
    fun `a song, an album and what isn't offered`() = withServer { source, _ ->
        val song = source.song(key(ItemKind.Song, "1"))
        assertEquals(listOf(3, 1, 900), listOf(song.track, song.disc, song.file.bitRate))
        assertEquals("flac" to 1_690_000_000_000, song.file.extension to song.addedAtMs)
        val album = source.album(key(ItemKind.Album, "2"))
        assertEquals("A" to 1, album.album.artists.single().name to album.songs.size)
        assertNull(source.favourites)
        assertNull(source.lyrics)
        assertFalse(source.convertsStreams)
    }

    @Test
    fun `a guest on an album is a name without a page`() {
        val credit = PlexItems("px").song(PlexItem("1", originalTitle = "Guest", grandparentTitle = "A", grandparentRatingKey = "3")).artists.single()
        assertEquals("Guest" to null, credit.name to credit.key)
    }

    @Test
    fun `genres are one library's own`() = withServer { source, server ->
        val genres = source.genres.all()
        assertEquals(listOf("1/77", "4/77"), genres.map { it.key.item })
        assertEquals(2, source.genres.songs(genres.last().key).items.size)
        assertEquals("77", server.requests.last().query("album.genre"))
    }

    @Test
    fun `the token is in a header, never in an address`() = withServer { source, server ->
        val stream = assertIs<MediaLocation.Http>(source.stream(key(ItemKind.Song, "1")))
        assertEquals("${server.url}/library/parts/5/1690000000/file.flac", stream.url)
        assertEquals("t0ken", stream.headers["X-Plex-Token"])
        val cover = assertIs<MediaLocation.Http>(source.cover(key(ItemKind.Cover, "/library/metadata/2/thumb/17"), 300))
        assertTrue(cover.url.startsWith("${server.url}/photo/:/transcode?url=") && "width=300" in cover.url, cover.url)
        assertFalse("t0ken" in "$stream${stream.cacheKey}$cover${cover.url}")
        assertProblem(Problem.NotFound) { source.cover(key(ItemKind.Cover, "/../x")) }
    }

    @Test
    fun `a play is counted`() = withServer({ Reply(200) }) { source, server ->
        source.plays.played(key(ItemKind.Song, "1"), 5)
        assertEquals("/:/scrobble" to "1", server.requests.single().let { it.path to it.query("key") })
        assertEquals(0, source.plays.flush())
    }

    @Test
    fun `a server without music says so`() = withServer({ answer(""""Directory":[{"key":"2","type":"movie"}]""") }) { source, _ ->
        assertProblem(Problem.NotFound) { source.check() }
    }

    @Test
    fun `signing in happens in the browser`() = inTemporaryFolder {
        var token = "null"
        MockServer { request ->
            when (request.path) {
                "/api/v2/pins" -> Reply("""{"id":5,"code":"abc","authToken":null}""", 201)
                "/api/v2/pins/5" -> Reply("""{"id":5,"code":"abc","authToken":$token}""")
                else -> Reply(
                    """[{"name":"Home","provides":"server","accessToken":"own","connections":[{"uri":"https://relay","relay":true},{"uri":"https://out"},
                    {"uri":"https://in","local":true}]},{"name":"Phone","provides":"client","connections":[]}]""",
                )
            }
        }.use { server ->
            val signIn = PlexSignIn(OkHttpClient(), "device-1", webAddress(server.url))
            val attempt = signIn.start()
            assertTrue(attempt.page.startsWith("https://app.plex.tv/auth#?clientID=device-1&code=abc"), attempt.page)
            assertNull(signIn.token(attempt))
            token = "\"t\""
            val plex = signIn.servers(assertNotNull(signIn.token(attempt))).single()
            assertEquals(listOf("https://in", "https://out", "https://relay"), plex.addresses)
            assertEquals("own", plex.token.value)
        }
    }

    @Test
    fun `similar songs and ratings`() = withServer({ request ->
        if (request.path == "/:/rate") Reply(200) else answer("\"Metadata\":[${song(8, ""","userRating":7.0""")}]")
    }) { source, server ->
        assertEquals("8" to 4, source.mixes.similar(key(ItemKind.Song, "1")).single().let { it.key.item to it.rating })
        assertEquals("/library/metadata/1/nearest", server.requests.last().path)
        source.ratings.set(key(ItemKind.Song, "1"), 4)
        assertEquals(listOf("PUT", "1", "8"), server.requests.last().let { listOf(it.method, it.query("key"), it.query("rating")) })
        source.ratings.set(key(ItemKind.Song, "1"), 0)
        assertEquals("-1", server.requests.last().query("rating"))
    }

    @Test
    fun `changing a playlist`() = withServer({ request ->
        when {
            request.path == "/identity" -> answer(""""machineIdentifier":"m1"""")
            request.path == "/playlists" -> answer(""""Metadata":[{"ratingKey":"8","title":"New"}]""")
            request.method == "GET" -> answer(""""totalSize":3,"Metadata":[${(1..3).joinToString(",") { song(it, ""","playlistItemID":${it * 10}""") }}]""")
            else -> Reply(200)
        }
    }) { source, server ->
        val editor = source.playlists.editor!!
        val list = key(ItemKind.Playlist, "7")
        fun last() = server.requests.last().let { "${it.method} ${it.path}" }
        val songs = (1..3).map { key(ItemKind.Song, "$it") }
        val address = "server://m1/com.plexapp.plugins.library/library/metadata"

        assertEquals(key(ItemKind.Playlist, "8"), editor.create("New", songs))
        assertEquals("POST /playlists" to "$address/1,2,3", last() to server.requests.last().query("uri"))
        assertProblem(Problem.NotSupported) { editor.create("Empty") }
        editor.add(list, songs.take(1))
        assertEquals("PUT /playlists/7/items" to "$address/1", last() to server.requests.last().query("uri"))
        editor.remove(list, setOf(1))
        assertEquals("DELETE /playlists/7/items/20", last())
        editor.reorder(list, listOf(songs[1], songs[2], songs[0]))
        assertEquals("PUT /playlists/7/items/10/move" to "30", last() to server.requests.last().query("after"))
        editor.delete(list)
        assertEquals("DELETE /playlists/7", last())
    }
}
