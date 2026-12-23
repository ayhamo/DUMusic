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
package org.simpmusic.fork.subsonic.api

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.auth.Credentials
import org.simpmusic.fork.subsonic.error.SubsonicException
import org.simpmusic.fork.subsonic.model.Extensions
import org.simpmusic.fork.subsonic.model.ServerInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SystemApiTest : SubsonicServerTest() {
    private val withKey by lazy { clientFor(server.url, Credentials.ApiKey("k-123")) }

    @Test
    fun ping() {
        val info = asked("ping") { system.ping() }
        assertEquals(ServerInfo("1.16.1", "navidrome", "0.66.0 (aabbccdd)", isOpenSubsonic = true), info)
    }

    @Test
    fun extensions() {
        val extensions = asked("getOpenSubsonicExtensions", answer = "extensions") { system.extensions() }
        assertTrue(extensions.has(Extensions.SONG_LYRICS, version = 2))
        assertFalse(extensions.has(Extensions.SONG_LYRICS, version = 3))
        assertFalse(extensions.has("sonicSimilarity"))
    }

    @Test
    fun `a password login is checked`() = runBlocking {
        server.answer("ok")
        server.answer("extensions")
        val login = client.system.checkLogin()
        assertEquals("ayla", login.username)
        assertTrue(login.extensions.has(Extensions.API_KEY))
    }

    @Test
    fun `an API key login is checked and finds its username`() = runBlocking {
        server.answer("extensions")
        server.answer("ok")
        server.answer("token_info")
        assertEquals("ayla", withKey.system.checkLogin().username)
        assertEquals(listOf("getOpenSubsonicExtensions", "ping", "tokenInfo"), server.requests.map { it.endpoint })
        server.requests.forEach {
            assertEquals("k-123", it.params["apiKey"])
            assertNull(it.params["u"], "a username beside the key is error 43")
        }
    }

    @Test
    fun `a server without API keys says so`() {
        server.answer("extensions_old")
        failure<SubsonicException.ApiKeyNotSupported> { withKey.system.checkLogin() }
        // Before OpenSubsonic: no such call, then "missing parameter u".
        server.reply("404 page not found", status = 404)
        server.fail(10, "missing parameter: 'u'")
        failure<SubsonicException.ApiKeyNotSupported> { clientFor(server.url, Credentials.ApiKey("k")).system.checkLogin() }
    }

    @Test
    fun `a wrong API key is a wrong login`() {
        server.answer("extensions")
        server.fail(44, "Invalid API key")
        assertEquals("Invalid API key", failure<SubsonicException.WrongLogin> { withKey.system.checkLogin() }.message)
    }

    @Test
    fun `a wrong address stays a wrong address with an API key`() {
        repeat(2) { server.reply("404 page not found", status = 404) }
        failure<SubsonicException.WrongPath> { withKey.system.checkLogin() }
    }
}
