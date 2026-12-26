/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.model.searchResult.songs.SongsResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import java.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

class PublicSongsTest {
    @Test
    fun `the account's order leads and nothing comes twice`() {
        val merged = mergeSongs(songs("a", "b"), songs("b", "x", "c", "y"), songs("c", "d"))
        assertEquals(listOf("a", "b", "x", "c", "y", "d"), merged.map { it.videoId })
    }

    @Test
    fun `both run at the same time`() =
        runBlocking {
            val extraRuns = CompletableDeferred<Unit>()
            val both =
                withExtra(
                    extra = {
                        extraRuns.complete(Unit)
                        Result.success("public")
                    },
                ) {
                    extraRuns.await()
                    Result.success("account")
                }
            assertEquals(Result.success("account") to "public", both)
        }

    @Test
    fun `a failed or slow extra is left out`() =
        runBlocking {
            val failed = withExtra<String, String>(extra = { Result.failure(IOException()) }) { Result.success("account") }
            assertEquals(Result.success("account") to null, failed)
            val slow = withExtra<String, String>(extra = { awaitCancellation() }, patience = 10.milliseconds) { Result.success("account") }
            assertEquals(Result.success("account") to null, slow)
            assertEquals(Result.success("account") to null, withExtra<String, String>(extra = null) { Result.success("account") })
        }

    @Test
    fun `when the search itself fails nobody waits for the extra`() =
        runBlocking {
            val (first, extra) = withExtra<String, String>(extra = { awaitCancellation() }) { Result.failure(IOException()) }
            assertTrue(first.isFailure)
            assertEquals(null, extra)
        }

    private fun songs(vararg ids: String): List<SongsResult> =
        ids.map {
            SongsResult(
                album = null,
                artists = null,
                category = null,
                duration = null,
                durationSeconds = null,
                feedbackTokens = null,
                isExplicit = null,
                resultType = null,
                thumbnails = null,
                title = it,
                videoId = it,
                videoType = null,
                year = "",
            )
        }
}
