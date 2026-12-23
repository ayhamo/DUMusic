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
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.PlaylistEditor
import org.simpmusic.fork.sources.Playlists
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.Listing
import org.simpmusic.fork.sources.model.Page
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourcePlaylist
import org.simpmusic.fork.sources.model.SourceSong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OwnPlaylistsTest {
    private val list = SourceKey("test", ItemKind.Playlist, "p")
    private var songs = listOf("a", "b", "c", "b").map(::key)
    private val done = mutableListOf<String>()

    /** Gives two songs at a time, whatever is asked for. */
    private val source = object : MusicSource by TestSource({ error("not in this test") }) {
        override val playlists = object : Playlists {
            override suspend fun all() = listOf(SourcePlaylist(list, "Mine", editable = true), SourcePlaylist(list.copy(item = "q"), "Another's"))

            override suspend fun songs(playlist: SourceKey, page: Page) = Listing.of(songs.drop(page.offset).take(2).map { SourceSong(it, "S") }, page, songs.size)

            override val editor = object : PlaylistEditor {
                override suspend fun create(name: String, songs: List<SourceKey>) = list.also { done += "create $name ${songs.items()}" }

                override suspend fun rename(playlist: SourceKey, name: String) = Unit

                override suspend fun delete(playlist: SourceKey) { done += "delete" }

                override suspend fun add(playlist: SourceKey, songs: List<SourceKey>) { done += "add ${songs.items()}" }

                override suspend fun remove(playlist: SourceKey, positions: Set<Int>) { done += "remove $positions" }

                override suspend fun reorder(playlist: SourceKey, songs: List<SourceKey>) { done += "reorder ${songs.items()}" }
            }
        }
    }
    private val playlists = OwnPlaylists { source }

    private fun key(item: String) = SourceKey("test", ItemKind.Song, item)

    private fun List<SourceKey>.items() = joinToString("") { it.item }

    private fun page(seen: String, next: Page?) = OwnPage(list, "Mine", "", null, seen.map { SourceSong(key("$it"), "S") }, next = next)

    private fun refused(change: suspend () -> Unit) {
        assertEquals(Problem.Changed, assertFailsWith<SourceException> { runBlocking { change() } }.problem)
        assertEquals(emptyList(), done)
    }

    @Test
    fun `a song goes into the user's own playlists, once`(): Unit = runBlocking {
        assertEquals(listOf("Mine"), playlists.forSong(key("a")).map { it.name })
        assertFalse(playlists.add(list, key("c")), "it is on the second page")
        assertTrue(playlists.add(list, key("d")))
        playlists.create("New", key("a"))
        assertEquals(listOf("add d", "create New a"), done)
    }

    @Test
    fun `a song is removed by its place, also before the rest was loaded`(): Unit = runBlocking {
        playlists.remove(page("abcb", next = null), 3)
        playlists.remove(page("ab", next = Page(2)), 1)
        assertEquals(listOf("remove [3]", "remove [1]"), done)
    }

    @Test
    fun `nothing is changed when the server's list isn't the one that was seen`() {
        refused { playlists.remove(page("ab", next = null), 1) }
        refused { playlists.remove(page("ba", next = Page(2)), 1) }
        refused { playlists.reorder(list, listOf("a", "b").map(::key), listOf("b", "a").map(::key)) }
        songs = emptyList()
        refused { playlists.remove(page("abcb", next = null), 0) }
    }

    @Test
    fun `a new order`(): Unit = runBlocking {
        playlists.reorder(list, songs, songs)
        playlists.reorder(list, songs, songs.reversed())
        assertEquals(listOf("reorder bcba"), done)
    }
}
