/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.model.browse.album.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SavedQueueOfTest {
    private val songs = listOf(song("a"), song("b"), song("c"))

    @Test
    fun `it keeps the songs, the song playing and the second`() {
        val saved = savedQueueOf(songs, index = 1, positionMs = 73_000)!!
        assertEquals(songs, saved.listTrack)
        assertEquals(1, saved.trackIndex)
        assertEquals(73_000, saved.positionMs)
        assertEquals("Song b", saved.name)
    }

    @Test
    fun `an empty queue is not saved`() = assertNull(savedQueueOf(emptyList(), 0, 0))

    @Test
    fun `a place outside the queue falls back to its nearest song from the start`() {
        val saved = savedQueueOf(songs, index = -1, positionMs = 73_000)!!
        assertEquals(0, saved.trackIndex)
        assertEquals(0, saved.positionMs)
    }

    private fun song(id: String) =
        Track(
            album = null,
            artists = null,
            duration = null,
            durationSeconds = null,
            isAvailable = true,
            isExplicit = false,
            likeStatus = null,
            thumbnails = null,
            title = "Song $id",
            videoId = id,
            videoType = null,
            category = null,
            feedbackTokens = null,
            resultType = null,
        )
}
