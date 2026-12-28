/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CanvasRulesTest {
    @AfterTest
    fun forget() = FailedClips.clear()

    @Test
    fun aFailedClipIsPassedOverForAWhile() {
        FailedClips.report("https://a/1.mp4", nowMs = 1_000)
        assertTrue(FailedClips.has("https://a/1.mp4", nowMs = 1_000 + FailedClips.KEEP_MS - 1))
        assertFalse(FailedClips.has("https://a/1.mp4", nowMs = 1_000 + FailedClips.KEEP_MS))
        assertFalse(FailedClips.has("https://a/2.mp4", nowMs = 1_000))
        assertFalse(FailedClips.has(null, nowMs = 1_000))
    }

    @Test
    fun theFirstArtistOfALine() {
        val lines = listOf("One, Two", "One & Two", "One × Two", "One x Two", "One X Two", "One feat. Two", "One ft Two", "One Featuring Two", "One with Two")
        for (line in lines) assertEquals("One", CanvasMatch.primaryArtist(line), line)
        assertEquals("Within Temptation", CanvasMatch.primaryArtist("Within Temptation"))
        assertEquals("Malcolm X", CanvasMatch.primaryArtist("Malcolm X"))
        assertEquals("With Confidence", CanvasMatch.primaryArtist("With Confidence"))
    }

    @Test
    fun aVideosTagWordsLeaveTheTitle() {
        assertEquals("Song", CanvasMatch.withoutVideoTags("Song (Official Music Video)"))
        assertEquals("Song", CanvasMatch.withoutVideoTags("Song [Official Audio] (4K)"))
        assertEquals("Song", CanvasMatch.withoutVideoTags("Song (M/V)"))
        assertEquals("Song (Live Video)", CanvasMatch.withoutVideoTags("Song (Live Video)"))
        assertEquals("Song (Remix) - B", CanvasMatch.withoutVideoTags("Song (Remix) [Lyrics] - B"))
        assertEquals("(Video)", CanvasMatch.withoutVideoTags("(Video)"))
        assertEquals("Song ()", CanvasMatch.withoutVideoTags("Song ()"))
    }
}
