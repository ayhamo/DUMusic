/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.kotlinytmusicscraper

import com.maxrave.domain.fork.ForkStream
import com.maxrave.domain.fork.ForkStreamSource
import com.maxrave.domain.fork.ForkStreams
import com.maxrave.kotlinytmusicscraper.models.MediaType
import com.maxrave.kotlinytmusicscraper.models.ResponseContext
import com.maxrave.kotlinytmusicscraper.models.response.PlayerResponse
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Our resolver beside YouTube's first answer. Nothing here reaches the network. */
class ForkStartTest {
    // Made first: it hands in the real resolver.
    private val youTube = YouTube().apply { visitorData = "made up" }
    private val real = ForkStreams.source
    private val link = "https://x/v?itag=251&clen=4000"
    private var asked = 0

    private val answer =
        PlayerResponse(
            responseContext = ResponseContext(serviceTrackingParams = null),
            playabilityStatus = PlayerResponse.PlayabilityStatus("OK", null),
            playerConfig = null,
            streamingData = null,
            videoDetails = null,
            playbackTracking = null,
            captions = null,
        )

    private fun resolver(find: suspend () -> ForkStream?) {
        ForkStreams.source =
            ForkStreamSource {
                asked++
                find()
            }
    }

    private fun stream() = ForkStream("TEST", link, 251, "audio/webm; codecs=\"opus\"", 130_000, null)

    private fun PlayerResponse?.link() = this?.streamingData?.adaptiveFormats?.single()?.url

    @AfterTest
    fun restore() {
        ForkStreams.source = real
    }

    @Test
    fun theSearchUnderWayIsAwaitedAndNotRepeated() =
        runBlocking {
            resolver { stream() }
            val ask = ForkAsk(251, keepItag = false)
            youTube.forkStart("start-1", ask)
            assertEquals(link, youTube.forkPlayer("start-1", answer, ask, null).link())
            assertEquals(1, asked)
        }

    @Test
    fun aSearchThatFoundNothingOrBrokeIsNotRepeated() =
        runBlocking {
            for (find in listOf<suspend () -> ForkStream?>({ null }, { error("broken") })) {
                asked = 0
                resolver(find)
                val ask = ForkAsk(251, keepItag = false)
                youTube.forkStart("start-2", ask)
                assertNull(youTube.forkPlayer("start-2", answer, ask, null))
                assertEquals(1, asked)
            }
        }

    @Test
    fun withoutAStartTheResolverIsAskedThen() =
        runBlocking {
            resolver { stream() }
            assertEquals(link, youTube.forkPlayer("start-3", answer, ForkAsk(251, keepItag = false), null).link())
            assertEquals(1, asked)
        }

    @Test
    fun aSearchNobodyNeedsEnds() =
        runBlocking {
            resolver { awaitCancellation() }
            val ask = ForkAsk(251, keepItag = false)
            youTube.forkStart("start-4", ask)
            yield()
            val live = Result.success(Triple<String?, PlayerResponse, MediaType>("cpn", answer, MediaType.Video))
            assertEquals(live, youTube.forkRescue("start-4", live, ask, null))
            assertTrue(ask.finding!!.isCancelled)
        }

    @Test
    fun whenYouTubeDoesNotAnswerOurLinkIsPlayed() =
        runBlocking {
            resolver { stream() }
            val ask = ForkAsk(251, keepItag = false)
            youTube.forkStart("start-5", ask)
            val rescued = youTube.forkRescue("start-5", Result.failure(RuntimeException("no answer")), ask, null)
            assertEquals(link, rescued.getOrThrow().second.link())
            assertEquals(1, asked)
        }
}
