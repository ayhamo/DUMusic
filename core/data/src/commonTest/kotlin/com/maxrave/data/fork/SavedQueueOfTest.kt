/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.model.browse.album.Track
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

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

    @Test
    fun `a double click is the same save and anything else is not`() {
        val saved = savedQueueOf(songs, index = 1, positionMs = 73_000)!!.copy(id = 9)
        assertTrue(sameSave(saved, savedQueueOf(songs, 1, 73_400)!!))
        assertFalse(sameSave(saved, savedQueueOf(songs, 1, 90_000)!!))
        assertFalse(sameSave(saved, savedQueueOf(songs, 2, 73_000)!!))
        assertFalse(sameSave(saved, savedQueueOf(songs + song("d"), 1, 73_000)!!))
        assertFalse(sameSave(saved, savedQueueOf(listOf(songs[2], songs[1], songs[0]), 1, 73_000)!!))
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
