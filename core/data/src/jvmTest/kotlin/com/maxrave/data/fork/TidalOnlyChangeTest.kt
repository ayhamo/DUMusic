/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.entities.NewFormatEntity
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class TidalOnlyChangeTest {
    private val a =
        NewFormatEntity(
            videoId = "a",
            itag = 251,
            mimeType = "audio/webm",
            codecs = "opus",
            bitrate = 130_000,
            sampleRate = 48_000,
            contentLength = 4000,
            loudnessDb = -7f,
            lengthSeconds = 200,
            playbackTrackingVideostatsPlaybackUrl = null,
            playbackTrackingAtrUrl = null,
            playbackTrackingVideostatsWatchtimeUrl = null,
            cpn = "1",
        )
    private val told = a.copy(bpm = 120, musicKey = "C", keyScale = "MAJOR")

    private fun seen(vararg rows: NewFormatEntity?) = runBlocking { flowOf(*rows).withoutTidalOnlyChanges().toList() }

    @Test
    fun `only the tempo and key are no new play`() {
        val b = a.copy(videoId = "b", cpn = "2")
        assertEquals(listOf(a, b, null, told), seen(a, told, b, null, told))
    }

    @Test
    fun `the same song played again is one`() {
        val again = told.copy(cpn = "3")
        assertEquals(listOf(a, again), seen(a, again))
        // A link of ours has no cpn, and neither does the next song's.
        val rescued = a.copy(cpn = null)
        assertEquals(listOf(rescued, null, rescued.copy(videoId = "b")), seen(rescued, null, rescued.copy(videoId = "b")))
    }
}
