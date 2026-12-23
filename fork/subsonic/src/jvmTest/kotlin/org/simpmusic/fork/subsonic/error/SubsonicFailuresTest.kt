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
package org.simpmusic.fork.subsonic.error

import org.simpmusic.fork.subsonic.SubsonicClient
import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.auth.Credentials
import org.simpmusic.fork.subsonic.http.Timeouts
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.net.ServerSocket
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What a listener reads when signing in fails, through a real connection. */
class SubsonicFailuresTest : SubsonicServerTest() {
    private inline fun <reified E : SubsonicException> pingFailure(): E = failure { client.system.ping() }

    @Test
    fun `nothing listens there`() {
        val port = ServerSocket(0).use { it.localPort }
        val error = failure<SubsonicException.NothingAnswered> { clientFor("http://127.0.0.1:$port").system.ping() }
        assertTrue(error.message!!.startsWith("Nothing answered at that address"))
        assertFalse("Tailscale" in error.message!!)
    }

    @Test
    fun `https to a plain http server suggests http`() {
        server.answer("ok")
        val address = server.url.replace("http://", "https://")
        val error = failure<SubsonicException.NoSecureConnection> { clientFor(address).system.ping() }
        assertTrue("start the address with http://" in error.message!!)
    }

    @Test
    fun `http to an https server suggests https`() {
        server.reply("Client sent an HTTP request to an HTTPS server.\n", status = 400)
        pingFailure<SubsonicException.HttpsNeeded>()
        server.reply("", status = 301, headers = mapOf("Location" to server.url.replace("http://", "https://") + "/rest/ping?t=x"))
        pingFailure<SubsonicException.HttpsNeeded>()
    }

    @Test
    fun `a redirect isn't followed, so the login stays here`() {
        server.reply("", status = 302, headers = mapOf("Location" to "https://sso.example.com/login?rd=secret"))
        assertEquals("https://sso.example.com/login", pingFailure<SubsonicException.Moved>().target)
        server.reply("", status = 302, headers = mapOf("Location" to "/music/rest/ping?u=x"))
        assertEquals(server.url + "/music", pingFailure<SubsonicException.Moved>().target)
        assertEquals(2, server.requests.size)
    }

    @Test
    fun `a wrong password keeps the server's own words`() {
        server.fail(40, "Wrong username or password")
        assertEquals("Wrong username or password", pingFailure<SubsonicException.WrongLogin>().message)
    }

    @Test
    fun `a proxy that turns the login away`() {
        server.reply("", status = 401)
        assertEquals("The server turned the login away (HTTP 401)", pingFailure<SubsonicException.WrongLogin>().message)
    }

    @Test
    fun `a server that wants an API key`() {
        server.fail(41, "Token authentication not supported")
        pingFailure<SubsonicException.PasswordNotSupported>()
    }

    @Test
    fun `a wrong path`() {
        server.reply("404 page not found", status = 404)
        assertTrue(pingFailure<SubsonicException.WrongPath>().message!!.startsWith("No Navidrome at that address"))
    }

    @Test
    fun `another web page`() {
        server.reply("<html><body>Router login</body></html>")
        pingFailure<SubsonicException.NotSubsonic>()
        server.reply("""{"hello":"world"}""")
        pingFailure<SubsonicException.NotSubsonic>()
    }

    @Test
    fun `a server error says try again`() {
        server.reply("bad gateway", status = 502)
        assertEquals("The server had an error (HTTP 502). Try again in a moment", pingFailure<SubsonicException.ServerFailure>().message)
    }

    @Test
    fun `a server too old, by its word or by its version`() {
        server.fail(30, "Incompatible Subsonic REST protocol version. Server must upgrade.", version = "1.14.0")
        pingFailure<SubsonicException.ServerTooOld>()
        server.fail(10, "Required parameter is missing.", version = "1.8.0")
        assertEquals("1.8.0", pingFailure<SubsonicException.ServerTooOld>().version)
    }

    @Test
    fun `a server that takes too long`() {
        val hasty = SubsonicClient(
            ServerAddress.of(server.url),
            Credentials.Password(USERNAME, PASSWORD),
            timeouts = Timeouts(readMillis = 200),
        )
        server.reply("{}", delayMs = 2_000)
        assertTrue(failure<SubsonicException.Timeout> { hasty.system.ping() }.message!!.startsWith("The server didn't answer in time"))
    }

    @Test
    fun `cancelling a call isn't a failure`() = runBlocking {
        server.reply("{}", delayMs = 2_000)
        assertNull(withTimeoutOrNull(200) { client.system.ping() })
    }

    @Test
    fun `no failure gives the login away`() {
        val port = ServerSocket(0).use { it.localPort }
        val failures = listOf(
            failure<SubsonicException> { clientFor("http://127.0.0.1:$port").system.ping() },
            server.reply("{}", delayMs = 1_000).let {
                failure<SubsonicException> {
                    SubsonicClient(
                        ServerAddress.of(server.url),
                        Credentials.Password(USERNAME, PASSWORD),
                        timeouts = Timeouts(readMillis = 100),
                    ).system.ping()
                }
            },
            server.reply("oops", status = 500).let { pingFailure<SubsonicException>() },
        )
        failures.forEach { error ->
            val trace = error.stackTraceToString() + error.detail
            listOf("t=", "s=", "u=", PASSWORD, "/rest/").forEach { assertFalse(it in trace, "$it in $trace") }
            assertNull(error.cause)
        }
    }

    @Test
    fun `too many requests is a reason to wait`() {
        server.reply("", status = 429)
        pingFailure<SubsonicException.ServerFailure>()
    }
}
