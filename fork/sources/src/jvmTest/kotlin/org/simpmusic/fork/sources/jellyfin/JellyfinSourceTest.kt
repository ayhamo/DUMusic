/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.jellyfin

import okhttp3.OkHttpClient
import org.simpmusic.fork.sources.MockServer
import org.simpmusic.fork.sources.MockServer.Reply
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.http.forSources
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.LyricsWord
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import java.time.OffsetDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JellyfinSourceTest {
    private fun id(number: Int) = "00000000-0000-0000-0000-%012d".format(number)

    private val userData = """"UserData":{"PlaybackPositionTicks":0,"PlayCount":4,"IsFavorite":true,"Played":true,"Key":"k","ItemId":"${id(1)}",
        "LastPlayedDate":"2026-12-01T10:00:00.0000000Z"}"""
    private val song = """{"Id":"${id(1)}","Type":"Audio","Name":"Song","ArtistItems":[{"Name":"A","Id":"${id(3)}"}],"Album":"Al","AlbumId":"${id(2)}",
        "AlbumPrimaryImageTag":"tag","ImageTags":{},"IndexNumber":3,"ParentIndexNumber":1,"RunTimeTicks":2000000000,"Genres":["Rock"],
        "DateCreated":"2026-01-01T00:00:00.0000000Z","NormalizationGain":-6.5,$userData}"""
    private val album = """{"Id":"${id(2)}","Type":"MusicAlbum","Name":"Al","AlbumArtists":[{"Name":"A","Id":"${id(3)}"}],"ImageTags":{"Primary":"t2"},"ChildCount":1}"""

    private fun list(vararg items: String, total: Int = items.size) = """{"Items":[${items.joinToString(",")}],"TotalRecordCount":$total,"StartIndex":0}"""

    private fun withServer(answer: (MockServer.Request) -> Reply, test: suspend (JellyfinSource, MockServer) -> Unit) = inTemporaryFolder { folder ->
        MockServer { request -> Reply(answer(request).status, answer(request).body, mapOf("Content-Type" to "application/json")) }.use { server ->
            val client = jellyfinClient(OkHttpClient().forSources(), server.url, "device-1", Secret("t0ken"))
            test(JellyfinSource(SourceInfo("jf", SourceKind.Jellyfin, "Home"), client, id(9), File(folder, "plays")), server)
        }
    }

    private fun key(kind: ItemKind, number: Int) = SourceKey("jf", kind, id(number))

    @Test
    fun `signing in gives a token`() = inTemporaryFolder {
        MockServer { Reply("""{"User":{"Id":"${id(9)}","Name":"me"},"AccessToken":"t0ken","ServerId":"s"}""") }.use { server ->
            val login = jellyfinClient(OkHttpClient().forSources(), server.url, "device-1", null).signIn("me", Secret("pw"))
            assertEquals(id(9) to "t0ken", login.userId to login.token.value)
            val request = server.requests.single()
            assertEquals("/Users/AuthenticateByName", request.path)
            assertTrue("\"Username\":\"me\"" in request.body && "\"Pw\":\"pw\"" in request.body)
            assertFalse("pw" in request.url.toString())
        }
        MockServer { Reply(401) }.use { server ->
            assertProblem(Problem.Login) { jellyfinClient(OkHttpClient().forSources(), server.url, "d", null).signIn("me", Secret("pw")) }
        }
    }

    @Test
    fun `songs with all there is`() = withServer({ Reply(list(song, total = 5)) }) { source, server ->
        val page = source.songs(SongOrder.MostPlayed, Page(2, 1))
        assertEquals(Page(3, 1) to 5, page.next to page.total)
        val song = page.items.single()
        assertEquals("own:song:jf:${id(1)}", song.key.toString())
        assertEquals("A" to key(ItemKind.Artist, 3), song.artists.single().let { it.name to it.key })
        assertEquals(200_000L, song.durationMs)
        assertEquals(true to 4L, song.favourite to song.playCount)
        assertEquals("${id(2)}/tag", song.cover!!.item)
        assertEquals(OffsetDateTime.parse("2026-01-01T00:00:00Z").toInstant().toEpochMilli(), song.addedAtMs)

        val request = server.requests.single()
        assertEquals("/Items", request.path)
        assertEquals(listOf("Audio", "PlayCount", "Descending", "2", "1"), listOf("includeItemTypes", "sortBy", "sortOrder", "startIndex", "limit").map { request.query(it) })
        assertTrue("Token=\"t0ken\"" in request.header("Authorization")!!)
        assertNull(source.songs(SongOrder.Random).next)
    }

    @Test
    fun `an album, an artist and a search`() = withServer({ request ->
        when {
            request.path.endsWith(id(2)) -> Reply(album)
            request.path.endsWith(id(3)) -> Reply("""{"Id":"${id(3)}","Type":"MusicArtist","Name":"A"}""")
            request.query("includeItemTypes") == "Audio" -> Reply(list(song))
            else -> Reply(list(album))
        }
    }) { source, server ->
        assertEquals("Song", source.album(key(ItemKind.Album, 2)).songs.single().title)
        assertEquals(id(2), server.requests.last().query("albumIds"))
        assertEquals("Al", source.artist(key(ItemKind.Artist, 3)).albums.single().name)
        assertEquals(id(3), server.requests.last().query("albumArtistIds"))
        val hits = source.search(" so ")
        assertEquals(listOf(1, 1, 1), listOf(hits.songs.size, hits.albums.size, hits.artists.size))
        assertEquals("so", server.requests.takeLast(3).single { it.path == "/Artists/AlbumArtists" }.query("searchTerm"))
        assertProblem(Problem.NotSupported) { source.albums(AlbumOrder.MostPlayed) }
        assertProblem(Problem.NotFound) { source.song(SourceKey("jf", ItemKind.Song, "../Users")) }
    }

    @Test
    fun `a search and the favourites ask for all three lists at once`() {
        val answer = { request: MockServer.Request -> Reply(list(if (request.query("includeItemTypes") == "Audio") song else album)) }
        withServer(MockServer.together(3, answer)) { source, _ ->
            assertEquals(listOf(1, 1, 1), source.search("so").run { listOf(songs.size, albums.size, artists.size) })
        }
        withServer(MockServer.together(3, answer)) { source, _ ->
            assertEquals(listOf(1, 1, 1), source.favourites.all().run { listOf(songs.size, albums.size, artists.size) })
        }
    }

    @Test
    fun `the token is in a header, never in an address`() = withServer({ Reply(404) }) { source, server ->
        val stream = assertIs<MediaLocation.Http>(source.stream(key(ItemKind.Song, 1)))
        assertEquals("${server.url}/Audio/${id(1)}/stream?static=true", stream.url)
        assertTrue("t0ken" in stream.headers.getValue("Authorization"))
        val small = assertIs<MediaLocation.Http>(source.stream(key(ItemKind.Song, 1), StreamQuality.Converted(128, "mp3")))
        assertTrue("maxStreamingBitrate=128000" in small.url && small.cacheKey != stream.cacheKey)
        val cover = assertIs<MediaLocation.Http>(source.cover(SourceKey("jf", ItemKind.Cover, "${id(2)}/tag"), 300))
        assertTrue("/Items/${id(2)}/Images/Primary" in cover.url && "maxWidth=300" in cover.url && "tag=tag" in cover.url, cover.url)
        for (location in listOf(stream, small, cover)) assertFalse("t0ken" in location.url + location + location.cacheKey)
    }

    @Test
    fun `playlists leave out films, genres and favourites`() = withServer({ request ->
        when {
            request.path.startsWith("/Playlists/") -> Reply(list(song, """{"Id":"${id(7)}","Type":"Movie"}"""))
            request.path == "/Genres" -> Reply(list("""{"Id":"${id(5)}","Type":"MusicGenre","Name":"Rock"}"""))
            request.method != "GET" -> Reply("""{"PlaybackPositionTicks":0,"PlayCount":1,"IsFavorite":true,"Played":true,"Key":"k","ItemId":"${id(1)}"}""")
            else -> Reply(list(song))
        }
    }) { source, server ->
        val playlist = source.playlists.songs(key(ItemKind.Playlist, 6))
        assertEquals(1 to 1, playlist.items.size to playlist.total) // the film is no missing song
        val rock = source.genres.all().single()
        source.genres.songs(rock.key)
        assertEquals(id(5), server.requests.last().query("genreIds"))
        assertEquals(1, source.favourites.all().songs.size)
        source.favourites.set(key(ItemKind.Song, 1), false)
        assertEquals("DELETE" to "/UserFavoriteItems/${id(1)}", server.requests.last().let { it.method to it.path })
    }

    @Test
    fun `a play has the time it was played at`() {
        val time = "2026-12-23T10:00:00Z"
        withServer({ Reply("""{"PlaybackPositionTicks":0,"PlayCount":1,"IsFavorite":true,"Played":true,"Key":"k","ItemId":"${id(1)}"}""") }) { source, server ->
            source.plays.played(key(ItemKind.Song, 1), OffsetDateTime.parse(time).toInstant().toEpochMilli())
            val request = server.requests.single()
            assertEquals("POST" to "/UserPlayedItems/${id(1)}", request.method to request.path)
            assertEquals(OffsetDateTime.parse(time).toInstant(), OffsetDateTime.parse(request.query("datePlayed")).toInstant())
            assertEquals(0, source.plays.flush())
            assertFalse(source.plays.showsPlaying)
        }
    }

    @Test
    fun `lyrics with words, and none`() {
        val lyrics = """{"Metadata":{},"Lyrics":[{"Text":"la li","Start":10000000,"Cues":[{"Position":0,"EndPosition":3,"Start":10000000,"End":15000000},
            {"Position":3,"EndPosition":99,"Start":15000000}]},{"Text":"end","Start":30000000}]}"""
        withServer({ Reply(lyrics) }) { source, _ ->
            val line = source.lyrics.lyrics(key(ItemKind.Song, 1))!!.lines.first()
            assertEquals(1_000L to 3_000L, line.startMs to line.endMs)
            assertEquals(listOf(LyricsWord(1_000, 1_500, "la "), LyricsWord(1_500, null, "li")), line.words)
        }
        withServer({ Reply(404) }) { source, _ -> assertNull(source.lyrics.lyrics(key(ItemKind.Song, 1))) }
    }

    @Test
    fun `lines of notes are no lyrics`() {
        fun lyrics(vararg lines: String) = """{"Metadata":{},"Lyrics":[${lines.withIndex().joinToString { (i, text) -> """{"Text":"$text","Start":${(i + 1) * 10_000_000}}""" }}]}"""
        withServer({ Reply(lyrics("la", "♪", "♪ li ♪")) }) { source, _ ->
            val lines = source.lyrics.lyrics(key(ItemKind.Song, 1))!!.lines
            assertEquals(listOf("la" to 2_000L, "♪ li ♪" to null), lines.map { it.text to it.endMs })
        }
        withServer({ Reply(lyrics("♪", "♫ ♫")) }) { source, _ -> assertNull(source.lyrics.lyrics(key(ItemKind.Song, 1))) }
    }

    @Test
    fun `failures keep their meaning`() {
        withServer({ Reply(401) }) { source, _ -> assertProblem(Problem.Login) { source.check() } }
        withServer({ Reply("<html>") }) { source, _ -> assertProblem(Problem.Server) { source.check() } }
        withServer({ Reply(200) }) { source, server ->
            server.close()
            val failure = assertProblem(Problem.Unreachable) { source.check() }
            assertFalse("127.0.0.1" in "$failure ${failure.detail}")
        }
    }

    @Test
    fun `an Instant Mix`() = withServer({ Reply(list(song)) }) { source, server ->
        assertEquals("Song", source.mixes.similar(key(ItemKind.Artist, 3), 7).single().title)
        val request = server.requests.last()
        assertEquals("/Items/${id(3)}/InstantMix" to "7", request.path to request.query("limit"))
    }

    @Test
    fun `changing a playlist`() {
        fun row(place: String, song: Int, type: String = "Audio") = """{"Id":"${id(song)}","Type":"$type","PlaylistItemId":"$place"}"""
        withServer({ request ->
            when {
                request.method == "GET" -> Reply(list(row("x", 1), row("film", 5, "Movie"), row("y", 2), row("z", 1)))
                request.path == "/Playlists" -> Reply("""{"Id":"${id(8).replace("-", "")}"}""")
                else -> Reply(204)
            }
        }) { source, server ->
            val editor = source.playlists.editor!!
            val list = key(ItemKind.Playlist, 7)
            val path = "/Playlists/${id(7)}/Items"
            fun last() = server.requests.last().let { "${it.method} ${it.path}" }

            assertEquals(key(ItemKind.Playlist, 8), editor.create("New", listOf(key(ItemKind.Song, 1))))
            assertTrue("\"Name\":\"New\"" in server.requests.last().body && id(1) in server.requests.last().body)
            editor.add(list, listOf(key(ItemKind.Song, 1)))
            assertEquals("POST $path" to id(1), last() to server.requests.last().query("ids"))
            editor.remove(list, setOf(2))
            assertEquals("DELETE $path" to "z", last() to server.requests.last().query("entryIds"))
            editor.reorder(list, listOf(1, 1, 2).map { key(ItemKind.Song, it) })
            assertEquals("POST $path/y/Move/3", last())
            assertProblem(Problem.Changed) { editor.reorder(list, listOf(key(ItemKind.Song, 1))) }
            editor.delete(list)
            assertEquals("DELETE /Items/${id(7)}", last())
        }
    }
}
