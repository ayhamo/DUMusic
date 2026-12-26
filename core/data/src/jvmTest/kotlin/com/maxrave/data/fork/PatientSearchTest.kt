/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException
import java.net.InetSocketAddress
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration

class PatientSearchTest {
    private val waits = ArrayList<Duration>()
    private val progress = ArrayList<Pair<Int, Duration?>>()
    private val asked = Collections.synchronizedList(ArrayList<String>())

    private fun search(
        items: List<String>,
        answer: (String) -> Result<String?>,
    ): Searched<String, String> =
        runBlocking {
            searchPatiently(
                items = items,
                together = 4,
                search = { item ->
                    asked += item
                    answer(item)
                },
                wait = { waits += it },
            ) { done, pause -> progress += done to pause }
        }

    @Test
    fun `without refusals nothing waits`() {
        val result = search(listOf("a", "b", "c", "d", "e")) { item -> Result.success(item.takeIf { it != "b" }) }
        assertEquals(setOf("a", "c", "d", "e"), result.found.keys)
        assertEquals(setOf("b"), result.missing)
        assertFalse(result.limited)
        assertEquals(emptyList<Duration>(), waits)
        assertEquals(listOf<Pair<Int, Duration?>>(4 to null, 5 to null), progress)
    }

    @Test
    fun `refused songs are asked again one by one after a pause`() {
        val refused = refusal(429)
        var refusals = 2
        val result =
            search(listOf("a", "b", "c")) { item ->
                if (item != "a" && refusals-- > 0) Result.failure(refused) else Result.success(item)
            }
        assertEquals(setOf("a", "b", "c"), result.found.keys)
        assertTrue(result.limited)
        assertEquals(listOf("a", "b", "c", "b", "c"), asked.toList())
        assertEquals(listOf(PAUSES[0], GAP_AFTER_REFUSAL), waits)
        assertEquals(listOf(1 to PAUSES[0], 1 to null, 2 to null, 3 to null), progress)
    }

    @Test
    fun `it gives up when the pauses are used up and keeps what it found`() {
        val refused = refusal(403)
        val result = search(List(10) { "$it" }) { if (it == "0") Result.success(it) else Result.failure(refused) }
        assertEquals(setOf("0"), result.found.keys)
        assertEquals(emptySet<String>(), result.missing)
        assertTrue(result.limited)
        assertEquals(PAUSES, waits)
    }

    @Test
    fun `refusals that keep coming back end it too`() {
        val refused = refusal(429)
        val seen = HashSet<String>()
        val result = search(List(100) { "$it" }) { if (seen.add(it)) Result.failure(refused) else Result.success(it) }
        assertTrue(result.found.size < 100)
        assertEquals(MOST_PAUSES, waits.count { it in PAUSES })
    }

    @Test
    fun `another failure neither waits nor counts as missing`() {
        val result = search(listOf("a", "b")) { if (it == "a") Result.failure(IOException("offline")) else Result.success(null) }
        assertEquals(setOf("b"), result.missing)
        assertEquals("offline", result.failure?.message)
        assertFalse(result.limited)
        assertEquals(emptyList<Duration>(), waits)
        assertFalse(refusal(500).isRefusal())
    }

    @Test
    fun `cancelling ends a pause`() =
        runBlocking {
            val refused = refusal(429)
            val paused = CompletableDeferred<Unit>()
            val job =
                launch {
                    searchPatiently<String, String>(
                        items = listOf("a"),
                        together = 4,
                        search = { Result.failure(refused) },
                        wait = {
                            paused.complete(Unit)
                            awaitCancellation()
                        },
                    ) { _, _ -> }
                }
            paused.await()
            job.cancelAndJoin()
            assertTrue(job.isCancelled)
        }

    /** What the YouTube client throws for [status]: it is set to fail on every answer that isn't a success. */
    private fun refusal(status: Int): Throwable {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") {
            it.sendResponseHeaders(status, -1)
            it.close()
        }
        server.start()
        return try {
            runBlocking {
                HttpClient { expectSuccess = true }.use { client ->
                    runCatching { client.get("http://127.0.0.1:${server.address.port}/") }.exceptionOrNull()!!
                }
            }
        } finally {
            server.stop(0)
        }
    }
}
