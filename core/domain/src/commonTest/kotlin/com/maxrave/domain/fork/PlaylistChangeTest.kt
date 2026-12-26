/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.utils.LocalResource
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class PlaylistChangeTest {
    private val loading = LocalResource.Loading<String>()
    private val success = LocalResource.Success("done")
    private val error = LocalResource.Error<String>("refused")

    @Test
    fun aSongYouTubeDidNotGetIsStoredAllTheSame() =
        runBlocking {
            assertEquals(PlaylistChange(stored = true, missedOnYouTube = true), flowOf(loading, success, error).playlistChange())
            assertEquals(PlaylistChange(stored = true, missedOnYouTube = false), flowOf(loading, success, success).playlistChange())
            assertEquals(PlaylistChange(stored = true, missedOnYouTube = false), flowOf(loading, success).playlistChange(), "not linked")
        }

    @Test
    fun whatFailedHereNeverCameToYouTube() =
        runBlocking {
            val failed = PlaylistChange(stored = false, missedOnYouTube = false)
            assertEquals(failed, flowOf(loading, error).playlistChange(), "the row is gone")
            assertEquals(failed, flowOf<LocalResource<String>>(loading).playlistChange(), "the playlist is gone")
        }

    @Test
    fun severalSayOneThingAndWhatYouTubeMissed() = runBlocking {
        val both = PlaylistChange(stored = true, missedOnYouTube = false)
        val here = PlaylistChange(stored = true, missedOnYouTube = true)
        val none = PlaylistChange(stored = false, missedOnYouTube = false)

        suspend fun List<PlaylistChange>.said() = told(2, "Added", "Error", "Not on YouTube") { stored, wanted -> "$stored of $wanted" }
        assertEquals(listOf("Added"), listOf(both, both).said())
        assertEquals(listOf("Added", "Not on YouTube"), listOf(here, here).said())
        assertEquals(listOf("Added: 1 of 2", "Not on YouTube"), listOf(here, none).said())
        assertEquals(listOf("Error"), listOf(none, none).said())
        assertEquals(listOf("Error"), emptyList<PlaylistChange>().said(), "their rows are gone")
    }
}
