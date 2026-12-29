/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import com.maxrave.kotlinytmusicscraper.models.response.BrowseResponse
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotifyapp.youtube.LibraryAccount
import org.simpmusic.fork.spotifyapp.youtube.YouTubeCalls
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A list may call itself complete only when it is: the sync deletes on complete ones. */
class LibraryAccountTest {
    private val youtube = TestYouTube()
    private val account = LibraryAccount(youtube, { "me" }, pause = {})

    private fun like(count: Int) = repeat(count) { youtube.liked += youtube.song("v$it", "Song $it") }

    @Test
    fun `every page makes it complete, in order`() = runBlocking {
        like(250)
        val songs = account.likedSongs()
        assertTrue(songs.complete)
        assertEquals(youtube.liked, songs.items.map { it.videoId })
        assertEquals(listOf("Song 0", "Artist", "200000"), songs.items[0].let { listOf(it.title, it.artists.single().name, "${it.durationMs}") })
    }

    @Test
    fun `a page that fails makes it incomplete`() = runBlocking {
        like(250)
        youtube.beforePage = { _, from -> if (from == 200) throw IOException("offline") }
        assertFalse(account.likedSongs().complete)
        youtube.beforePage = { _, from -> if (from == 200) error("an answer in another shape") }
        assertFalse(account.likedSongs().complete)
        youtube.beforePage = { _, _ -> error("not even the first page") }
        assertFailsWith<IOException> { account.likedSongs() }
        Unit
    }

    @Test
    fun `pages that go round make it incomplete`() = runBlocking {
        like(250)
        youtube.pageSize = 0
        assertFalse(account.likedSongs().complete)
    }

    @Test
    fun `a row nobody can read makes it incomplete, a greyed out song is in the list`() = runBlocking {
        like(3)
        youtube.row = { if (it != "v1") null else """{"musicResponsiveListItemRenderer":{"playlistItemData":{"videoId":"v1"},"flexColumns":[{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[{"text":"Song 1"}]}}}]}}""" }
        val greyed = account.likedSongs()
        assertTrue(greyed.complete)
        assertEquals(listOf("v0", "v1", "v2"), greyed.items.map { it.videoId })

        youtube.row = { if (it != "v1") null else """{"musicResponsiveListItemRenderer":{"flexColumns":[]}}""" }
        assertFalse(account.likedSongs().complete)
        youtube.row = { if (it != "v1") null else """{"somethingNewRenderer":{}}""" }
        assertFalse(account.likedSongs().complete)
    }

    @Test
    fun `a list is counted when the header says the same`() = runBlocking {
        like(250)
        youtube.playlists["PL1"] = TestYouTube.Playlist("Mine", mutableListOf("v1", "v2"))
        youtube.playlists["PL2"] = TestYouTube.Playlist("Empty")
        assertTrue(account.likedSongs().counted)
        assertTrue(account.playlistSongs("PL1")!!.counted)
        assertTrue(account.playlistSongs("PL2")!!.counted)
        youtube.countShown = 251
        assertEquals(true to false, account.likedSongs().let { it.complete to it.counted })
        assertEquals(true to false, account.playlistSongs("PL1")!!.let { it.complete to it.counted })
        assertFalse(account.playlistSongs("PL2")!!.counted)
    }

    @Test
    fun `near the most likes YouTube Music shows it is never complete`() = runBlocking {
        like(4_499)
        assertTrue(account.likedSongs().complete)
        youtube.liked += youtube.song("one more", "One more")
        assertFalse(account.likedSongs().complete)
        like(1_000)
        assertEquals(5_000, account.likedSongs().items.size)
        assertFalse(account.likedSongs().complete)
    }

    @Test
    fun `suggestions below a playlist aren't its songs`() = runBlocking {
        val ids = List(100) { youtube.song("v$it", "Song $it") }
        youtube.suggestions = true
        youtube.playlists["PL1"] = TestYouTube.Playlist("Mine", ids.take(30).toMutableList())
        youtube.playlists["PL2"] = TestYouTube.Playlist("Full page", ids.toMutableList())
        assertEquals(30 to true, account.playlistSongs("PL1")!!.let { it.items.size to it.complete })
        assertEquals(100 to true, account.playlistSongs("PL2")!!.let { it.items.size to it.complete })
        youtube.countShown = 120
        assertFalse(account.playlistSongs("PL2")!!.complete, "a full page, and the header says there is more")
    }

    @Test
    fun `only the user's own playlists, from every page of the library`() = runBlocking {
        repeat(40) { youtube.playlists["PL$it"] = TestYouTube.Playlist("List $it", own = it % 2 == 0) }
        val lists = account.playlists()
        assertTrue(lists.complete)
        assertEquals(List(20) { "PL${it * 2}" to "List ${it * 2}" }, lists.items.map { it.id to it.name })
        assertEquals(true, account.playlistSongs("PL0")?.complete, "an empty playlist is a whole one")
    }

    @Test
    fun `playlists are looked into a few at a time`() = runBlocking {
        repeat(40) { youtube.playlists["PL$it"] = TestYouTube.Playlist("List $it") }
        var running = 0
        var most = 0
        val slow = object : YouTubeCalls by youtube {
            override suspend fun page(browseId: String): BrowseResponse {
                most = maxOf(most, ++running)
                delay(10)
                return youtube.page(browseId).also { running-- }
            }
        }
        val lists = LibraryAccount(slow, { "me" }, pause = {}).playlists()
        assertEquals(List(40) { "PL$it" }, lists.items.map { it.id })
        assertEquals(4, most)
    }

    @Test
    fun `one playlist that can't be looked into fails them all`() = runBlocking {
        repeat(9) { youtube.playlists["PL$it"] = TestYouTube.Playlist("List $it") }
        youtube.beforePage = { name, _ -> if (name == "VLPL5") error("an answer in another shape") }
        assertFailsWith<IOException> { account.playlists() }
        Unit
    }

    @Test
    fun `a playlist that can't be read is a failure and not a deleted one`() = runBlocking {
        assertFailsWith<IOException> { account.playlistSongs("PL9") }
        Unit
    }

    @Test
    fun `it stops between two songs when no more may be changed`() = runBlocking {
        listOf("a", "b", "c").forEach { youtube.song(it, it) }
        assertFailsWith<IllegalStateException> { account.like(listOf("a", "b", "c")) { check(youtube.liked.isEmpty()) { "another account" } } }
        assertEquals(listOf("a"), youtube.liked)
    }

    @Test
    fun `every occurrence of a song is taken away`() = runBlocking {
        listOf("a", "b").forEach { youtube.song(it, it) }
        youtube.playlists["PL1"] = TestYouTube.Playlist("Mine", mutableListOf("a", "b", "a"))
        account.removeFromPlaylist("PL1", listOf("a"))
        assertEquals(listOf("remove PL1 a VLPL1-0", "remove PL1 a VLPL1-2"), youtube.changes)
        assertEquals(listOf("b"), youtube.playlists.getValue("PL1").videoIds)
    }

    @Test
    fun `nothing is taken away from a playlist that didn't come whole`() = runBlocking {
        youtube.playlists["PL1"] = TestYouTube.Playlist("Mine", MutableList(150) { youtube.song("v$it", "Song $it") })
        youtube.beforePage = { _, from -> if (from == 100) throw IOException("offline") }
        assertFailsWith<IOException> { account.removeFromPlaylist("PL1", listOf("v0", "v120")) }
        assertTrue(youtube.changes.isEmpty())
        youtube.beforePage = { _, _ -> }
        account.removeFromPlaylist("PL1", listOf("v0", "v120"))
        assertEquals(148, youtube.playlists.getValue("PL1").videoIds.size)
    }
}
