/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.kotlinytmusicscraper

import com.maxrave.domain.fork.ForkStream
import com.maxrave.kotlinytmusicscraper.models.ResponseContext
import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ForkPlayerTest {
    @Test
    fun mediumIsTakenOnlyAsMedium() {
        assertTrue(forkQualityFits(asked = 251, got = 251, keepItag = false, canHaveHigh = true))
        assertFalse(forkQualityFits(asked = 251, got = 140, keepItag = false, canHaveHigh = true))
        assertFalse(forkQualityFits(asked = 251, got = 140, keepItag = false, canHaveHigh = true, listed = setOf(140, 251)))
    }

    @Test
    fun aSongWithoutOpusIsTakenAsItIs() {
        assertTrue(forkQualityFits(asked = 251, got = 140, keepItag = false, canHaveHigh = true, listed = setOf(139, 140)))
        assertFalse(forkQualityFits(asked = 251, got = 140, keepItag = true, canHaveHigh = true, listed = setOf(139, 140)))
    }

    @Test
    fun lowIsAnyLowStream() {
        assertTrue(forkQualityFits(asked = 250, got = 139, keepItag = false, canHaveHigh = false, listed = setOf(139, 250)))
        assertTrue(forkQualityFits(asked = 250, got = 249, keepItag = false, canHaveHigh = false))
        assertFalse(forkQualityFits(asked = 250, got = 140, keepItag = false, canHaveHigh = false))
        assertFalse(forkQualityFits(asked = 250, got = 139, keepItag = true, canHaveHigh = false))
    }

    @Test
    fun highFallsToMediumOnlyWithoutPremium() {
        assertTrue(forkQualityFits(asked = 774, got = 141, keepItag = false, canHaveHigh = true))
        assertFalse(forkQualityFits(asked = 774, got = 251, keepItag = false, canHaveHigh = true))
        assertTrue(forkQualityFits(asked = 774, got = 251, keepItag = false, canHaveHigh = false))
        // YouTube names a 256 kbps stream only to an account that can play it: no second look for the others
        assertTrue(forkQualityFits(asked = 774, got = 251, keepItag = false, canHaveHigh = true, listed = setOf(139, 140, 249, 251)))
        assertFalse(forkQualityFits(asked = 774, got = 251, keepItag = false, canHaveHigh = true, listed = setOf(140, 141, 251)))
        assertTrue(forkQualityFits(asked = 774, got = 140, keepItag = false, canHaveHigh = false, listed = setOf(139, 140)))
        assertFalse(forkQualityFits(asked = 774, got = 139, keepItag = false, canHaveHigh = false, listed = setOf(139, 251)))
    }

    @Test
    fun aPartlyStoredSongKeepsItsExactStream() {
        assertFalse(forkQualityFits(asked = 774, got = 141, keepItag = true, canHaveHigh = true))
        assertFalse(forkQualityFits(asked = 774, got = 251, keepItag = true, canHaveHigh = false))
        assertTrue(forkQualityFits(asked = 251, got = 251, keepItag = true, canHaveHigh = false))
    }

    @Test
    fun dubsAreTakenOnlyWhenAskedFor() {
        val dub = "https://x/v?itag=251&xtags=acont%3Ddubbed-auto%3Alang%3Dvi"
        val original = "https://x/v?itag=251&xtags=acont%3Doriginal%3Alang%3Den-US"
        assertTrue(forkLanguageFits("https://x/v?itag=251", "vi"))
        assertFalse(forkLanguageFits(dub, null))
        assertTrue(forkLanguageFits(dub, "vi"))
        assertTrue(forkLanguageFits(original, null))
        assertFalse(forkLanguageFits(original, "vi"))
    }

    @Test
    fun aRefusedAnswerStillCarriesOurLink() {
        val refused =
            PlayerResponse(
                responseContext = ResponseContext(serviceTrackingParams = null),
                playabilityStatus = PlayerResponse.PlayabilityStatus("LOGIN_REQUIRED", "Sign in"),
                playerConfig = null,
                streamingData = null,
                videoDetails = null,
                playbackTracking = null,
                captions = null,
            )
        val stream = ForkStream("VISIONOS_0_1", "https://x/v?itag=251&clen=4000&expire=1600", 251, "audio/webm; codecs=\"opus\"", 130_000, -7.5)
        val answer = forkResponse(refused, stream, nowSeconds = 1000)
        val format = answer.streamingData!!.adaptiveFormats.single()
        assertEquals("OK", answer.playabilityStatus.status)
        assertEquals(600, answer.streamingData.expiresInSeconds)
        // A device clock a day ahead: the link's own time looks long past, the resolver's does not.
        val ahead = forkResponse(refused, stream.copy(expiresAtSeconds = 88_000), nowSeconds = 87_400)
        assertEquals(600, ahead.streamingData!!.expiresInSeconds)
        assertEquals(4000L, format.contentLength)
        assertTrue(format.isAudio)
        assertEquals(-7.5, answer.playerConfig?.audioConfig?.loudnessDb)

        // YouTube's own figure stays; only a missing one is filled in.
        fun loudness(
            youTube: Double?,
            ours: Double?,
        ) = forkResponse(
            refused.copy(playerConfig = PlayerResponse.PlayerConfig(PlayerResponse.PlayerConfig.AudioConfig(youTube, -9.0))),
            stream.copy(loudnessDb = ours),
            nowSeconds = 1000,
        ).playerConfig!!.audioConfig
        assertEquals(PlayerResponse.PlayerConfig.AudioConfig(-7.5, -9.0), loudness(youTube = null, ours = -7.5))
        assertEquals(PlayerResponse.PlayerConfig.AudioConfig(0.0, -9.0), loudness(youTube = 0.0, ours = -7.5))
        assertNull(loudness(youTube = null, ours = null).loudnessDb)

        // The listed format keeps its details, and every other link is dropped.
        val listed = answer.copy(streamingData = answer.streamingData.copy(adaptiveFormats = listOf(format.copy(audioSampleRate = 48_000), format.copy(itag = 140))))
        val again = forkResponse(listed, stream, nowSeconds = 1000).streamingData!!.adaptiveFormats
        assertEquals(48_000, again.first { it.itag == 251 }.audioSampleRate)
        assertNull(again.first { it.itag == 140 }.url)
    }
}
