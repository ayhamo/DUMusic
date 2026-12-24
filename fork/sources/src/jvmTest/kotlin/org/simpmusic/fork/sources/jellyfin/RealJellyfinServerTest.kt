/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */

package org.simpmusic.fork.sources.jellyfin

import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assume.assumeNotNull
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceInfo
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.assertProblem
import org.simpmusic.fork.sources.audio
import org.simpmusic.fork.sources.http.forSources
import org.simpmusic.fork.sources.inTemporaryFolder
import org.simpmusic.fork.sources.media.MediaLocation
import java.io.File
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Against a real server, and skipped without one. `JELLYFIN_TEST_SERVER` is its address; its user `tester` has the
 * password `test-only`, and its music library holds `full.flac` and `v24.mp3` from this module's test files.
 */
class RealJellyfinServerTest {
    private val server: String? = System.getenv("JELLYFIN_TEST_SERVER")
    private val http = OkHttpClient().forSources()

    @BeforeTest
    fun skipWithoutServer() = assumeNotNull(server)

    private fun client(token: Secret? = null) = jellyfinClient(http, server!!, "musicfork-test", token)

    private fun test(run: suspend (JellyfinSource) -> Unit) = inTemporaryFolder { folder ->
        val login = client().signIn("tester", Secret("test-only"))
        run(JellyfinSource(SourceInfo("jf", SourceKind.Jellyfin, "Test"), client(login.token), login.userId, File(folder, "plays")))
    }

    private suspend fun JellyfinSource.full() = songs().items.single { it.file.extension == "flac" }

    private fun bytes(at: MediaLocation): ByteArray {
        val location = assertIs<MediaLocation.Http>(at)
        val request = Request.Builder().url(location.url).apply { location.headers.forEach { (name, value) -> header(name, value) } }.build()
        return http.newCall(request).execute().use { answer ->
            assertEquals(200, answer.code)
            answer.body.bytes()
        }
    }

    @Test
    fun `a wrong password is a login problem`() {
        assertProblem(Problem.Login) { client().signIn("tester", Secret("wrong")) }
    }

    @Test
    fun `the library is listed, found and streamed`() = test { source ->
        source.check()
        assertEquals(2, source.songs().items.size)
        val song = source.full()
        assertEquals("Größe – 大", song.title)
        assertTrue(source.search("Größe").songs.any { it.key == song.key })
        val album = checkNotNull(song.albumKey)
        assertTrue(source.albums().items.any { it.key == album })
        assertTrue(source.album(album).songs.any { it.key == song.key })
        source.artists()
        source.genres.all()
        assertContentEquals(audio("full.flac"), bytes(source.stream(song.key)))
        song.cover?.let { assertTrue(bytes(source.cover(it, 100)).isNotEmpty()) }
    }

    @Test
    fun `hearts and plays arrive`() = test { source ->
        val song = source.full().key
        source.favourites.set(song, true)
        assertEquals(true, source.song(song).favourite)
        assertEquals(listOf(song), source.favourites.all().songs.map { it.key })
        source.favourites.set(song, false)
        assertEquals(false, source.song(song).favourite)

        val before = source.song(song).playCount ?: 0
        source.plays.played(song, System.currentTimeMillis())
        assertEquals(0, source.plays.flush())
        assertEquals(before + 1, source.song(song).playCount)
    }

    @Test
    fun `a playlist is made, changed and deleted`() = test { source ->
        val (first, second) = source.songs().items.map { it.key }
        val editor = checkNotNull(source.playlists.editor)
        val list = editor.create("Test", listOf(first))
        editor.add(list, listOf(second))
        assertEquals(listOf(first, second), source.playlists.songs(list).items.map { it.key })
        editor.reorder(list, listOf(second, first))
        assertEquals(listOf(second, first), source.playlists.songs(list).items.map { it.key })
        editor.remove(list, setOf(0))
        assertEquals(listOf(first), source.playlists.songs(list).items.map { it.key })
        // Jellyfin still saves a new list for a moment, and a name given meanwhile is lost.
        delay(1_000)
        editor.rename(list, "Renamed")
        assertEquals("Renamed", source.playlists.all().single { it.key == list }.name)
        editor.delete(list)
        assertTrue(source.playlists.all().none { it.key == list })
    }

    @Test
    fun `removing a song that is twice in a playlist never takes both`() = test { source ->
        val song = source.full().key
        val other = source.songs().items.first { it.key != song }.key
        val editor = checkNotNull(source.playlists.editor)
        val list = editor.create("Twice", listOf(song, other, song))
        editor.add(list, listOf(song))
        val before = source.playlists.songs(list).items.map { it.key }
        val place = before.indexOf(song)
        val refused = try {
            editor.remove(list, setOf(place))
            false
        } catch (e: SourceException) {
            assertEquals(Problem.NotSupported, e.problem)
            true
        }
        val after = source.playlists.songs(list).items.map { it.key }
        // For whoever runs this: what a real server does with copies.
        println("twice: put in 3 times, kept ${before.count { it == song }}, removing one was ${if (refused) "refused" else "done"}, left ${after.count { it == song }}")
        assertEquals(if (refused) before else before.filterIndexed { i, _ -> i != place }, after)
        editor.delete(list)
    }
}
