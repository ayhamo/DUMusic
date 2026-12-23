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
package org.simpmusic.fork.subsonic.http

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.error.SubsonicException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class TransportTest : SubsonicServerTest() {
    @Test
    fun `every call names the user, the app and the format, and never the password`() = runBlocking {
        server.answer("ok")
        client.system.ping()
        val request = server.requests.single()
        assertEquals("/rest/ping", request.path)
        assertEquals(listOf("ayla", "TestApp", "json"), listOf("u", "c", "f").map { request.params[it] })
        assertFalse(PASSWORD in request.query)
    }

    @Test
    fun `the oldest version is named first, then the server's own`() = runBlocking {
        repeat(2) { server.answer("ok") }
        repeat(2) { client.system.ping() }
        assertEquals(listOf<String?>("1.13.0", "1.16.1"), server.requests.map { it.params["v"] })
    }

    @Test
    fun `a server under a path`() = runBlocking {
        server.answer("ok")
        clientFor(server.url + "/navidrome/").system.ping()
        assertEquals("/navidrome/rest/ping", server.requests.single().path)
    }

    @Test
    fun `an error text that repeats the login loses it`() {
        val key = org.simpmusic.fork.subsonic.auth.Credentials.ApiKey("k-123")
        server.fail(0, "bad request apiKey=k-123")
        val error = failure<SubsonicException.Refused> { clientFor(server.url, key).system.ping() }
        assertEquals("bad request apiKey=…", error.message)
    }
}
