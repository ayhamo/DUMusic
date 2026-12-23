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
package org.simpmusic.fork.spotifyapp

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotifyapp.youtube.LibraryAccount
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
    fun `a playlist that can't be read is a failure and not a deleted one`() = runBlocking {
        assertFailsWith<IOException> { account.playlistSongs("PL9") }
        Unit
    }

    @Test
    fun `every occurrence of a song is taken away`() = runBlocking {
        listOf("a", "b").forEach { youtube.song(it, it) }
        youtube.playlists["PL1"] = TestYouTube.Playlist("Mine", mutableListOf("a", "b", "a"))
        account.removeFromPlaylist("PL1", listOf("a"))
        assertEquals(listOf("remove PL1 a VLPL1-0", "remove PL1 a VLPL1-2"), youtube.changes)
        assertEquals(listOf("b"), youtube.playlists.getValue("PL1").videoIds)
    }
}
