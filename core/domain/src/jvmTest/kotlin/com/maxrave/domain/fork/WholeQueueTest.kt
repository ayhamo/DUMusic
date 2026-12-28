/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.QueueData
import com.maxrave.domain.repository.LocalPlaylistRepository
import com.maxrave.domain.repository.SongRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals

class WholeQueueTest {
    private inline fun <reified T> fake(crossinline answer: (method: String, args: Array<Any?>) -> Any?): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, args -> answer(method.name, args ?: emptyArray()) } as T

    /** The songs read from this queue, whose second one plays. */
    private fun read(playlist: String?, continuation: String?, pages: (String) -> Flow<Pair<ArrayList<Track>?, String?>>): List<String> {
        val queue = MutableStateFlow<QueueData?>(QueueData(data = QueueData.Data(listOf("a", "b", "c", "b").map(::track), playlistId = playlist, continuation = continuation)))
        val player =
            fake<MediaPlayerHandler> { method, _ ->
                when (method) {
                    "getQueueData" -> queue
                    "currentOrderIndex" -> 1
                    else -> error("$method was called")
                }
            }
        val songs = fake<SongRepository> { method, args -> if (method == "getContinueTrack") pages(args[1] as String) else error("$method was called") }
        val playlists = fake<LocalPlaylistRepository> { method, _ -> error("$method was called") }
        return runBlocking { WholeQueue(player, songs, playlists).songs().map { it.mediaId } }
    }

    private fun page(vararg ids: String, next: String?) = flowOf(ids.mapTo(ArrayList(), ::track) as ArrayList<Track>? to next)

    @Test
    fun `the playlist's other pages come after the songs that are next and the played ones last`() {
        val songs = read("PL1", "one") { if (it == "one") page("d", "c", next = "two") else page("e", next = null) }
        assertEquals(listOf("b", "c", "d", "e", "a"), songs)
    }

    @Test
    fun `a page that fails or comes again ends it`() {
        assertEquals(listOf("b", "c", "d", "a"), read("PL1", "one") { if (it == "one") page("d", next = "two") else flowOf(null to null) })
        assertEquals(listOf("b", "c", "d", "a"), read("PL1", "one") { if (it == "one") page("d", next = "two") else flow { error("offline") } })
        assertEquals(listOf("b", "c", "d", "a"), read("PL1", "one") { page("d", next = "one") })
    }

    @Test
    fun `a radio is only what is still to come`() {
        assertEquals(listOf("b", "c"), read("RDAMVMabc", "one") { error("a radio has no end") })
    }

    @Test
    fun `a very long playlist ends somewhere`() {
        var n = 0
        val songs = read("PL1", "0") { flowOf(ArrayList((0 until 3000).map { track("s${n++}") }) as ArrayList<Track>? to "$n") }
        assertEquals(WholeQueue.MOST_SONGS, songs.size)
    }

    private fun track(id: String) =
        Track(
            album = null, artists = null, duration = null, durationSeconds = null, isAvailable = false, isExplicit = false, likeStatus = null, thumbnails = null,
            title = id, videoId = id, videoType = null, category = null, feedbackTokens = null, resultType = null,
        )
}
