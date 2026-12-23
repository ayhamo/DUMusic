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
package org.simpmusic.fork.spotify.developer

import io.ktor.http.HttpMethod
import io.ktor.http.Url
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.simpmusic.fork.spotify.MockSpotify
import org.simpmusic.fork.spotify.MockSpotify.Reply
import org.simpmusic.fork.spotify.TestTime
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.http.SpotifyHttp
import java.io.FileNotFoundException
import java.net.ServerSocket
import java.net.URI
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DeveloperAccountTest {
    private val clock = TestTime()
    private var tokenAnswer = Reply(200, """{"access_token":"new","refresh_token":"second","expires_in":3600}""")
    private var apiAnswer = Reply(200, """{"id":"me","display_name":"Me"}""")
    private val server = MockSpotify { if (it.path == "/token") tokenAnswer else apiAnswer }
    private val http = SpotifyHttp(time = clock.time)
    private val old = Connection("0".repeat(32), "old", "first", clock.nowMs + 3_600_000, "me", "Me")
    private val store = TestConnectionStore(old)
    private val account = DeveloperAccount(http, store, clock.time, server.url + "/token", server.url + "/v1")

    @AfterTest
    fun close() {
        http.close()
        server.close()
    }

    private fun get() = runBlocking { account.send(HttpMethod.Get, "/me") }

    private fun form() = parseQueryString(server.requests.last { it.path == "/token" }.body)

    @Test
    fun `the sign-in address follows PKCE`() {
        // The example of RFC 7636.
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", ConnectionRequest.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
        val request = ConnectionRequest.create(" " + "aB3".repeat(10) + "12 ")
        val asked = Url(request.address).parameters
        assertEquals("http://127.0.0.1:43827/callback", asked["redirect_uri"])
        assertEquals("S256", asked["code_challenge_method"])
        assertTrue("user-library-modify" in asked["scope"]!!.split(' '))
        assertFalse(request.verifier in request.address)
        assertFailsWith<IllegalArgumentException> { ConnectionRequest.create("my app") }
    }

    @Test
    fun `only the answer to this request counts, also after the app was restarted`() {
        val first = ConnectionRequest.create("0".repeat(32))
        val request = Json.decodeFromString(ConnectionRequest.serializer(), Json.encodeToString(ConnectionRequest.serializer(), first))
        val state = Url(first.address).parameters["state"]
        assertIs<ConnectionRequest.Answer.NotOurs>(request.codeIn("code=x&state=other"))
        assertIs<ConnectionRequest.Answer.NotOurs>(request.codeIn("error=access_denied"))
        assertEquals("access_denied", assertIs<ConnectionRequest.Answer.Refused>(request.codeIn("error=access_denied&state=$state")).reason)
        assertEquals("x", assertIs<ConnectionRequest.Answer.Code>(request.codeIn("?code=x&state=$state")).code)
    }

    @Test
    fun `the browser's answer is caught on this device`(): Unit = runBlocking {
        val port = ServerSocket(0).use { it.localPort }
        val request = ConnectionRequest.create("0".repeat(32))
        val state = Url(request.address).parameters["state"]
        val ready = CompletableDeferred<Unit>()
        val answer = async { BrowserAnswer(port).await(request, "Done") { ready.complete(Unit) } }
        ready.await()
        fun open(path: String) = URI("http://127.0.0.1:$port$path").toURL().openStream().use { it.readBytes().decodeToString() }
        assertFailsWith<FileNotFoundException> { open("/favicon.ico") }
        open("/callback?code=stranger&state=wrong")
        assertEquals("Done", open("/callback?code=mine&state=$state"))
        assertEquals("mine", assertIs<ConnectionRequest.Answer.Code>(answer.await()).code)
    }

    @Test
    fun `connecting saves the tokens with their owner`(): Unit = runBlocking {
        val request = ConnectionRequest.create("1".repeat(32))
        account.connect(request, "code")
        assertEquals(Connection("1".repeat(32), "new", "second", clock.nowMs + 3_600_000, "me", "Me"), store.connection)
        assertEquals("authorization_code", form()["grant_type"])
        assertEquals(request.verifier, form()["code_verifier"])
        assertFalse("new" in store.connection.toString())
    }

    @Test
    fun `an account Spotify doesn't let in leaves the old connection`(): Unit = runBlocking {
        apiAnswer = Reply(403, """{"error":{"message":"User not registered"}}""")
        assertFailsWith<SpotifyException.Refused> { account.connect(ConnectionRequest.create("1".repeat(32)), "code") }
        assertEquals(old, store.connection)
    }

    @Test
    fun `an expired token is renewed first, and a missing new refresh token keeps the old one`() {
        clock.nowMs += 3_600_000
        tokenAnswer = Reply(200, """{"access_token":"new","expires_in":3600}""")
        get()
        assertEquals("first", form()["refresh_token"])
        assertEquals("new", server.requests.last().login)
        assertEquals("first", store.connection?.refreshToken)
    }

    @Test
    fun `a refused token is renewed once and the request sent again`() {
        server.once(401)
        get()
        assertEquals(listOf("old", "", "new"), server.requests.map { it.login })
        assertEquals("second", store.connection?.refreshToken)
    }

    @Test
    fun `access taken back ends the connection, an unreachable server doesn't`() {
        clock.nowMs += 3_600_000
        tokenAnswer = Reply(503)
        assertFailsWith<SpotifyException.Unavailable> { get() }
        assertFalse(store.connection!!.ended)

        tokenAnswer = Reply(400, """{"error":"invalid_grant"}""")
        assertFailsWith<SpotifyException.AccessTaken> { get() }
        assertTrue(store.connection!!.ended)
        val asked = server.requests.size
        assertFailsWith<SpotifyException.AccessTaken> { get() }
        assertEquals(asked, server.requests.size)
    }

    @Test
    fun `tokens are never sent to another server`(): Unit = runBlocking {
        assertFailsWith<SpotifyException.UnknownAnswer> { account.send(HttpMethod.Get, "https://example.com/v1/me") }
        assertTrue(server.requests.isEmpty())
    }
}
