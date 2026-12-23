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
package org.simpmusic.fork.sources.emby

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
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EmbySourceTest {
    private val song = """{"Id":"11","Type":"Audio","Name":"Song","ArtistItems":[{"Name":"A","Id":"3"}],"Album":"Al","AlbumId":"2","AlbumPrimaryImageTag":"tag",
        "IndexNumber":3,"ParentIndexNumber":1,"RunTimeTicks":2000000000,"DateCreated":"2026-01-01T00:00:00.0000000Z",
        "MediaSources":[{"Size":10,"Container":"flac","Bitrate":900000,"MediaStreams":[{"Type":"Audio","SampleRate":44100,"BitDepth":16}]}],
        "UserData":{"IsFavorite":true,"PlayCount":4,"LastPlayedDate":"2026-12-01T10:00:00.0000000Z"}}"""

    private fun list(vararg items: String, total: Int = items.size) = """{"Items":[${items.joinToString(",")}],"TotalRecordCount":$total}"""

    private fun withServer(answer: (MockServer.Request) -> Reply, test: suspend (EmbySource, MockServer) -> Unit) = inTemporaryFolder { folder ->
        MockServer(answer).use { server ->
            val client = EmbyClient(webAddress(server.url), "device-1", Secret("t0ken"), OkHttpClient().forSources())
            test(EmbySource(SourceInfo("em", SourceKind.Emby, "Home"), client, "9", File(folder, "plays")), server)
        }
    }

    private fun key(kind: ItemKind, id: String) = SourceKey("em", kind, id)

    @Test
    fun `signing in gives a token`() = inTemporaryFolder {
        MockServer { Reply("""{"User":{"Id":"9"},"AccessToken":"t0ken"}""") }.use { server ->
            val login = EmbyClient(webAddress(server.url), "device-1", null, OkHttpClient().forSources()).signIn("m\"e", Secret("pw"))
            assertEquals("9" to "t0ken", login.user.id to login.token)
            val request = server.requests.single()
            assertEquals("/emby/Users/AuthenticateByName", request.path)
            assertEquals("""{"Username":"m\"e","Pw":"pw"}""", request.body)
            assertTrue("DeviceId=\"device-1\"" in request.header("X-Emby-Authorization")!!)
        }
    }

    @Test
    fun `songs with all there is`() = withServer({ Reply(list(song, total = 5)) }) { source, server ->
        val page = source.songs(page = Page(2, 1))
        assertEquals(Page(3, 1), page.next)
        val song = page.items.single()
        assertEquals(200_000L, song.durationMs)
        assertEquals(listOf(900, 16, 44_100), listOf(song.file.bitRate, song.file.bitDepth, song.file.sampleRate))
        assertEquals("2/tag", song.cover!!.item)
        val request = server.requests.single()
        assertEquals("/emby/Users/9/Items", request.path)
        assertEquals("t0ken", request.header("X-Emby-Token"))
        assertEquals("Audio", request.query("IncludeItemTypes"))
    }

    @Test
    fun `an album, a search and favourites`() = withServer({ request ->
        if (request.path.endsWith("/2")) Reply("""{"Id":"2","Name":"Al","AlbumArtist":"A"}""") else Reply(list(song))
    }) { source, server ->
        val album = source.album(key(ItemKind.Album, "2"))
        assertEquals("A" to 1, album.album.artists.single().name to album.songs.size)
        assertEquals("2", server.requests.last().query("ParentId"))
        assertEquals(1, source.search("so").artists.size)
        assertEquals("so" to "/emby/Artists/AlbumArtists", server.requests.last().let { it.query("SearchTerm") to it.path })
        assertEquals(1, source.favourites.all().songs.size)
        source.favourites.set(key(ItemKind.Song, "11"), true)
        assertEquals("POST" to "/emby/Users/9/FavoriteItems/11", server.requests.last().let { it.method to it.path })
        assertNull(source.lyrics)
    }

    @Test
    fun `the token is in a header, never in an address`() = withServer({ Reply(404) }) { source, server ->
        val stream = assertIs<MediaLocation.Http>(source.stream(key(ItemKind.Song, "11")))
        assertEquals("${server.url}/emby/Audio/11/stream?static=true", stream.url)
        assertEquals("t0ken", stream.headers["X-Emby-Token"])
        val cover = assertIs<MediaLocation.Http>(source.cover(key(ItemKind.Cover, "2/tag"), 300))
        assertEquals("${server.url}/emby/Items/2/Images/Primary?maxWidth=300&tag=tag", cover.url)
        assertFalse("t0ken" in "$stream$cover${stream.cacheKey}")
        val sly = assertIs<MediaLocation.Http>(source.stream(key(ItemKind.Song, "../../Users")))
        assertFalse(sly.url.startsWith("${server.url}/emby/Users"), sly.url)
    }

    @Test
    fun `a play has its time, in UTC`() = withServer({ Reply("{}") }) { source, server ->
        source.plays.played(key(ItemKind.Song, "11"), Instant.parse("2026-12-23T10:20:30Z").toEpochMilli())
        val request = server.requests.single()
        assertEquals("/emby/Users/9/PlayedItems/11" to "20261223102030", request.path to request.query("DatePlayed"))
        assertEquals(0, source.plays.flush())
    }

    @Test
    fun `failures keep their meaning`() {
        withServer({ Reply(401) }) { source, _ -> assertProblem(Problem.Login) { source.check() } }
        withServer({ Reply("<html>") }) { source, _ -> assertProblem(Problem.Server) { source.check() } }
    }

    @Test
    fun `an Instant Mix`() = withServer({ Reply(list(song)) }) { source, server ->
        assertEquals("Song", source.mixes.similar(key(ItemKind.Song, "11"), 7).single().title)
        val request = server.requests.last()
        assertEquals(listOf("/emby/Items/11/InstantMix", "9", "7"), listOf(request.path, request.query("UserId"), request.query("Limit")))
    }

    @Test
    fun `changing a playlist`() {
        fun row(place: String, song: Int, type: String = "Audio") = """{"Id":"$song","Type":"$type","PlaylistItemId":"$place"}"""
        withServer({ request ->
            when {
                request.method == "GET" -> Reply(list(row("x", 1), row("film", 5, "Movie"), row("y", 2)))
                request.path == "/emby/Playlists" -> Reply("""{"Id":"8"}""")
                else -> Reply(204)
            }
        }) { source, server ->
            val editor = source.playlists.editor!!
            val list = key(ItemKind.Playlist, "7")
            fun last() = server.requests.last().let { "${it.method} ${it.path}" }

            assertEquals(key(ItemKind.Playlist, "8"), editor.create("New", listOf(key(ItemKind.Song, "1"))))
            assertEquals("New" to "1", server.requests.last().let { it.query("Name") to it.query("Ids") })
            editor.add(list, listOf(key(ItemKind.Song, "1"), key(ItemKind.Song, "2")))
            assertEquals("POST /emby/Playlists/7/Items" to "1,2", last() to server.requests.last().query("Ids"))
            editor.remove(list, setOf(1))
            assertEquals("DELETE /emby/Playlists/7/Items" to "y", last() to server.requests.last().query("EntryIds"))
            editor.reorder(list, listOf(key(ItemKind.Song, "2"), key(ItemKind.Song, "1")))
            assertEquals(2, server.requests.count { "/Move/" in it.path })
            editor.delete(list)
            assertEquals("DELETE /emby/Items/7", last())
        }
    }
}
