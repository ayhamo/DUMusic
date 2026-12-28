/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.navidrome

import org.simpmusic.fork.sources.MockServer
import org.simpmusic.fork.sources.MockServer.Reply
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.AlbumOrder
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SongOrder
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.subsonic.SubsonicClient
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.auth.Credentials
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NavidromeSourceTest {
    private val song = """{"id":"s1","title":"Song","album":"Al","albumId":"al1","artist":"A & B","artists":[{"id":"a1","name":"A"},{"id":"b1","name":"B"}],
        "track":3,"discNumber":1,"year":2014,"genre":"Rock","duration":200,"coverArt":"mf-s1","size":10,"suffix":"FLAC","bitRate":900,"bitDepth":0,
        "samplingRate":44100,"replayGain":{"trackGain":-6.5},"starred":"2026-01-01T00:00:00Z","playCount":4}"""

    /** Answers each endpoint from [answers]; One that starts with "error" is a refusal. */
    private fun withServer(vararg answers: Pair<String, String>, test: suspend (NavidromeSource, MockServer) -> Unit) = inTemporaryFolder { folder ->
        val byEndpoint = answers.toMap()
        MockServer { request ->
            val content = byEndpoint[request.path.substringAfterLast('/')]
            val status = if (content?.startsWith("\"error\"") == true) "failed" else "ok"
            Reply("""{"subsonic-response":{"status":"$status","version":"1.16.1","type":"navidrome","openSubsonic":true${if (content.isNullOrEmpty()) "" else ",$content"}}}""")
        }.use { server ->
            val client = SubsonicClient(ServerAddress.of(server.url), Credentials.Password("me", "s3cret"))
            NavidromeSource(SourceInfo("nav", SourceKind.Navidrome, "Home"), client, "me", File(folder, "plays")).use { test(it, server) }
        }
    }

    private fun key(kind: ItemKind, id: String) = SourceKey("nav", kind, id)

    @Test
    fun `a song with everything`() = withServer("getSong" to "\"song\":$song") { source, _ ->
        val song = source.song(key(ItemKind.Song, "s1"))
        assertEquals(listOf("A" to "own:artist:nav:a1", "B" to "own:artist:nav:b1"), song.artists.map { it.name to it.key.toString() })
        assertEquals(200_000, song.durationMs)
        assertEquals("flac", song.file.extension)
        assertNull(song.file.bitDepth)
        assertEquals(-6.5, song.replayGainDb)
        assertEquals(true, song.favourite)
    }

    @Test
    fun `pages of songs and albums`() = withServer(
        "search3" to "\"searchResult3\":{\"song\":[$song]}",
        "getAlbumList2" to """"albumList2":{"album":[{"id":"al1","name":"Al","created":"2026-01-01T00:00:00Z"}]}""",
        "getRandomSongs" to "\"randomSongs\":{\"song\":[$song]}",
    ) { source, server ->
        assertEquals(Page(8, 1), source.songs(page = Page(7, 1)).next)
        assertEquals("7", server.requests.last().query("songOffset"))
        assertNull(source.songs(SongOrder.Random, Page(limit = 1)).next)
        assertEquals("al1", source.albums(AlbumOrder.Newest, Page(limit = 900)).items.single().key.item)
        assertEquals("500", server.requests.last().query("size"))
        assertProblem(Problem.NotSupported) { source.songs(SongOrder.MostPlayed) }
        assertEquals(1, source.search("song").songs.size)
        assertEquals(emptyList(), source.search(" ").songs)
    }

    @Test
    fun `playlists say which can be changed`() = withServer(
        "getPlaylists" to """"playlists":{"playlist":[{"id":"1","name":"a","readonly":true},{"id":"2","name":"b","owner":"Me"},{"id":"3","name":"c","owner":"you"}]}""",
        "getPlaylist" to "\"playlist\":{\"id\":\"2\",\"name\":\"b\",\"entry\":[$song]}",
        "createPlaylist" to """"playlist":{"id":"9","name":"n"}""",
    ) { source, server ->
        assertEquals(listOf(false, true, false), source.playlists.all().map { it.editable })
        val songs = source.playlists.songs(key(ItemKind.Playlist, "2"))
        assertEquals(1, songs.items.size)
        val editor = source.playlists.editor!!
        assertEquals("own:playlist:nav:9", editor.create("n", songs.items.map { it.key }).toString())
        assertEquals("s1", server.requests.last().query("songId"))
        assertProblem(Problem.NotFound) { editor.add(key(ItemKind.Playlist, "2"), listOf(SourceKey("other", ItemKind.Song, "x"))) }
    }

    @Test
    fun `the login is only where it is needed`() = withServer { source, server ->
        val stream = assertIs<MediaLocation.Http>(source.stream(key(ItemKind.Song, "s1")))
        assertTrue(stream.url.startsWith("${server.url}/rest/stream") && "format=raw" in stream.url && "u=me" in stream.url)
        assertFalse("s3cret" in stream.url)
        for (text in listOf(stream.toString(), stream.cacheKey)) assertFalse("u=me" in text || "&s=" in text, text)
        val converted = source.stream(key(ItemKind.Song, "s1"), StreamQuality.Converted(128))
        assertTrue("maxBitRate=128" in converted.cacheKey)
        assertTrue("size=300" in source.cover(key(ItemKind.Cover, "mf-s1"), 300).cacheKey)
    }

    @Test
    fun `favourites, plays and lyrics`() = withServer(
        "getStarred2" to "\"starred2\":{\"song\":[$song]}",
        "getLyricsBySongId" to """"lyricsList":{"structuredLyrics":[{"lang":"en","synced":true,"line":[{"start":100,"value":"la"}]}]}""",
        "getOpenSubsonicExtensions" to """"openSubsonicExtensions":[{"name":"songLyrics","versions":[1]}]""",
    ) { source, server ->
        val song = source.favourites.all().songs.single().key
        source.favourites.set(key(ItemKind.Album, "al1"), false)
        assertEquals("unstar" to "al1", server.requests.last().let { it.path.substringAfterLast('/') to it.query("albumId") })

        source.plays.playing(song)
        assertEquals("false", server.requests.last().query("submission"))
        source.plays.played(song, 5_000)
        assertEquals("true" to "5000", server.requests.last().let { it.query("submission") to it.query("time") })
        assertEquals(0, source.plays.flush())

        assertEquals("la" to 100L, source.lyrics.lyrics(song)!!.lines.single().let { it.text to it.startMs })
    }

    @Test
    fun `lines of notes are no lyrics`() {
        fun lyrics(vararg lines: String) = arrayOf(
            "getLyricsBySongId" to """"lyricsList":{"structuredLyrics":[{"lang":"en","synced":true,"line":[
                ${lines.withIndex().joinToString { (i, text) -> """{"start":${(i + 1) * 1000},"value":"$text"}""" }}]}]}""",
            "getOpenSubsonicExtensions" to """"openSubsonicExtensions":[{"name":"songLyrics","versions":[1]}]""",
        )
        withServer(*lyrics("la", "♪", "♪ li ♪")) { source, _ ->
            val lines = source.lyrics.lyrics(key(ItemKind.Song, "s1"))!!.lines
            assertEquals(listOf("la" to 2_000L, "♪ li ♪" to null), lines.map { it.text to it.endMs })
        }
        withServer(*lyrics("♪", "♫ ♫")) { source, _ -> assertNull(source.lyrics.lyrics(key(ItemKind.Song, "s1"))) }
    }

    @Test
    fun `failures keep their meaning`() {
        withServer("ping" to """"error":{"code":40,"message":"Wrong username or password"}""") { source, _ ->
            assertEquals("Wrong username or password", assertProblem(Problem.Login) { source.check() }.message)
        }
        withServer("getAlbum" to """"error":{"code":70,"message":"gone"}""") { source, _ ->
            assertProblem(Problem.NotFound) { source.album(key(ItemKind.Album, "x")) }
        }
    }

    @Test
    fun `similar songs and ratings`() = withServer("getSimilarSongs2" to "\"similarSongs2\":{\"song\":[$song]}", "getSong" to "\"song\":$song") { source, server ->
        assertEquals(listOf("s1"), source.mixes.similar(key(ItemKind.Artist, "a1"), 7).map { it.key.item })
        assertEquals("a1" to "7", server.requests.last().let { it.query("id") to it.query("count") })
        assertProblem(Problem.NotSupported) { source.mixes.similar(key(ItemKind.Playlist, "1")) }
        assertEquals(0, source.song(key(ItemKind.Song, "s1")).rating)
        source.ratings.set(key(ItemKind.Song, "s1"), 4)
        assertEquals("s1" to "4", server.requests.last().let { it.query("id") to it.query("rating") })
    }

    @Test
    fun `radio stations with a logo`() = withServer(
        "getInternetRadioStations" to """"internetRadioStations":{"internetRadioStation":[{"id":"r1","name":"Jazz","streamUrl":"http://radio/jazz"},
            {"id":"r2","name":"Rock","streamUrl":"http://radio/rock.pls","coverArt":"logo"}]}""",
    ) { source, _ ->
        val stations = source.radio.stations()
        assertEquals(listOf("own:radio:nav:r1", "own:radio:nav:r2"), stations.map { it.key.toString() })
        assertEquals(listOf("ra-r1", "logo"), stations.map { it.cover?.item })
        assertEquals("http://radio/jazz", stations.first().streamUrl)
    }

    @Test
    fun `the queue another device saved`() = withServer(
        "getPlayQueue" to """"playQueue":{"entry":[{"id":"s0","title":"First"},$song],"current":"s1","position":61000,"changed":"2026-01-01T00:00:00Z","changedBy":"Phone"}""",
        "savePlayQueue" to "",
    ) { source, server ->
        val place = checkNotNull(source.queue.read())
        assertEquals("Song", place.songs[place.index].title)
        assertEquals(61_000, place.positionMs)
        assertEquals(1_767_225_600_000, place.savedAtMs)
        source.queue.save(listOf(key(ItemKind.Song, "s0"), key(ItemKind.Song, "s1")), key(ItemKind.Song, "s1"), 5_000)
        assertTrue(server.requests.last().path.endsWith("savePlayQueue"))
    }

    @Test
    fun `a saved place in a song that was deleted starts at the beginning`() = withServer(
        "getPlayQueue" to """"playQueue":{"entry":[$song],"current":"gone","position":61000}""",
    ) { source, _ ->
        val place = checkNotNull(source.queue.read())
        assertEquals(0 to 0L, place.index to place.positionMs)
    }

    @Test
    fun `a playlist says when songs are missing in the answer`() = withServer(
        "getPlaylist" to "\"playlist\":{\"id\":\"2\",\"name\":\"b\",\"songCount\":3,\"entry\":[$song]}",
    ) { source, _ ->
        val songs = source.playlists.songs(key(ItemKind.Playlist, "2"))
        assertEquals(1 to 3, songs.items.size to songs.total)
        assertNull(songs.next)
    }

    @Test
    fun `a playlist with songs missing in the answer isn't changed`() = withServer(
        "getPlaylist" to "\"playlist\":{\"id\":\"2\",\"name\":\"b\",\"songCount\":3,\"entry\":[$song]}",
    ) { source, server ->
        val editor = source.playlists.editor!!
        assertProblem(Problem.Server) { editor.remove(key(ItemKind.Playlist, "2"), setOf(0)) }
        assertProblem(Problem.Server) { editor.reorder(key(ItemKind.Playlist, "2"), listOf(key(ItemKind.Song, "s1"))) }
        assertTrue(server.requests.all { it.path.endsWith("getPlaylist") })
    }
}
