/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import com.maxrave.domain.data.model.browse.album.Track
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OpenedListTest {
    private val found = SpotifyRow("Song", "Artist", null, Found.Missing, null, "none").shown()
    private val one = SpotifyRow("One", "Artist", "picture", Found.Sure, found.copy(videoId = "a"), "one")
    private val again = one.copy(title = "One (Deluxe)", key = "deluxe")
    private val lost = SpotifyRow("Lost", "Artist", "picture", Found.Missing, null, "lost")

    private class Lists(private val rows: Flow<List<SpotifyRow>>) : SpotifyLists {
        override suspend fun playlists() = emptyList<SpotifyListInfo>()

        override suspend fun mixes() = emptyList<SpotifyListInfo>()

        override fun open(id: String) = rows

        override suspend fun suggestions(key: String) = emptyList<Track>()

        override suspend fun search(query: String) = emptyList<Track>()

        override suspend fun correct(key: String, track: Track?) = Unit
    }

    private object Links : MusicLinks {
        override suspend fun open(link: MusicLink) = LinkTarget.Missing

        override fun songs(link: MusicLink) = flowOf(LinkedSongs(emptyList(), complete = false))
    }

    private fun opened(rows: Flow<List<SpotifyRow>>) = OpenedList("id", isLink = false, Lists(rows), Links).also { runBlocking { it.load() } }

    @Test
    fun `a trouble keeps the rows that came before it`() {
        val list = opened(
            flow {
                emit(listOf(one))
                throw SpotifyTrouble(SpotifyTrouble.Kind.Offline)
            },
        )
        assertEquals(OpenedListState(listOf(one), working = false, trouble = SpotifyTrouble.Kind.Offline), list.state.value)
    }

    @Test
    fun `a correction is for every row of the song and a queue holds each song once`() {
        val list = opened(flowOf(listOf(one, lost, again, lost)))
        assertEquals(listOf("a"), list.state.value.tracks().map { it.videoId })
        list.corrected("lost", found.copy(videoId = "b"))
        assertEquals(listOf(Found.Sure, Found.Sure, Found.Sure, Found.Sure), list.state.value.rows.map { it.found })
        assertEquals(listOf("a", "b"), list.state.value.tracks().map { it.videoId })
        list.corrected("one", null)
        assertEquals(Found.Missing, list.state.value.rows.first().found)
        assertEquals(3, list.state.value.playable)
    }

    /** Corrects after the first of two times the same [rows] come. */
    private fun correctedWhileLoading(rows: List<SpotifyRow>, key: String, track: Track?): OpenedListState = runBlocking {
        val gate = CompletableDeferred<Unit>()
        val list = OpenedList("id", isLink = false, Lists(flow { emit(rows); gate.await(); emit(rows) }), Links)
        val loading = launch { list.load() }
        list.state.first { it.rows.isNotEmpty() }
        list.corrected(key, track)
        gate.complete(Unit)
        loading.join()
        list.state.value
    }

    @Test
    fun `a correction holds while more songs are looked up`() {
        val picked = correctedWhileLoading(listOf(one, lost), "lost", found.copy(videoId = "b"))
        assertEquals(listOf(Found.Sure, Found.Sure), picked.rows.map { it.found })
        assertEquals(listOf("a", "b"), picked.tracks().map { it.videoId })
        val refused = correctedWhileLoading(listOf(one, lost), "one", null)
        assertEquals(listOf(one.copy(track = null, found = Found.Missing), lost), refused.rows)
    }

    @Test
    fun `a new load believes what was saved`() {
        val list = opened(flowOf(listOf(one)))
        list.corrected("one", null)
        runBlocking { list.load() }
        assertEquals(listOf(one), list.state.value.rows)
    }

    @Test
    fun `a link's list is asked for by its address`() = runBlocking {
        val list = OpenedList("https://open.spotify.com/playlist/4uLU6hMCjMI75M1A2tKUQC", isLink = true, Lists(flowOf(listOf(one))), Links)
        list.load()
        assertEquals(OpenedListState(working = false, complete = false), list.state.value)
    }

    @Test
    fun `a row shows Spotify's song with the id of the found one`() {
        val shown = one.shown()
        assertEquals(listOf("One", "a", "picture"), listOf(shown.title, shown.videoId, shown.thumbnails?.single()?.url))
        assertNull(lost.shown().videoId.ifEmpty { null })
    }
}
