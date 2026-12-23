/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
package org.simpmusic.fork.spotify.http

import io.ktor.http.HttpMethod
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotify.DAY_MS
import org.simpmusic.fork.spotify.HOUR_MS
import org.simpmusic.fork.spotify.MockSpotify
import org.simpmusic.fork.spotify.TestTime
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SpotifyHttpTest {
    private val clock = TestTime()
    private val server = MockSpotify { MockSpotify.Reply(200, "fine") }
    private val http = SpotifyHttp(time = clock.time)

    @AfterTest
    fun close() {
        http.close()
        server.close()
    }

    private fun send(method: HttpMethod = HttpMethod.Get, service: Service = Service.Developer) =
        runBlocking { http.send(Call(service, method, server.url + "/x")) }

    @Test
    fun `requests are spaced out`() {
        repeat(3) { send() }
        assertEquals(listOf(350L, 350L), clock.waits)
    }

    @Test
    fun `a short break is waited out and the request sent again`() {
        server.once(429, "{}", "Retry-After" to "5")
        assertEquals("fine", send(HttpMethod.Put).body)
        assertEquals(listOf(5_000L), clock.waits)
    }

    @Test
    fun `a long break stops this service at once and leaves the others alone`() {
        server.once(429, "{}", "Retry-After" to "3600")
        val start = clock.nowMs
        assertEquals(start + HOUR_MS, assertFailsWith<SpotifyException.RateLimited> { send() }.untilMs)
        assertFailsWith<SpotifyException.RateLimited> { send() }
        assertEquals(1, server.requests.size)
        send(service = Service.Web)

        clock.nowMs = start + HOUR_MS
        assertEquals("fine", send().body)
    }

    @Test
    fun `the daily quota is told apart and no break is longer than a day`() {
        server.once(429, """{"error":{"status":429,"reason":"QUOTA_EXCEEDED"}}""")
        assertTrue(assertFailsWith<SpotifyException.RateLimited> { send() }.dailyQuota)
        assertEquals(DAY_MS, SpotifyHttp.breakMs("99999999", quota = false))
        assertEquals(60_000, SpotifyHttp.breakMs("soon", quota = false))
    }

    @Test
    fun `a failing server is asked again with growing pauses`() {
        repeat(3) { server.once(503) }
        assertEquals("fine", send().body)
        assertEquals(listOf(1_000L, 2_000L, 4_000L), clock.waits)

        repeat(4) { server.once(503) }
        assertFailsWith<SpotifyException.Unavailable> { send() }
    }

    @Test
    fun `a change is not repeated when it may have been made`() {
        server.once(503)
        assertFailsWith<SpotifyException.Unavailable> { send(HttpMethod.Post) }
        assertEquals(1, server.requests.size)
    }
}
