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
package org.simpmusic.fork.subsonic

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.auth.Credentials
import org.simpmusic.fork.subsonic.error.SubsonicException
import kotlin.test.AfterTest
import kotlin.test.assertEquals

/** A client signed in to a [MockSubsonicServer]. */
abstract class SubsonicServerTest {
    protected val server = MockSubsonicServer()
    protected val client: SubsonicClient by lazy { clientFor(server.url) }

    @AfterTest
    fun stop() {
        client.close()
        server.close()
    }

    protected fun clientFor(address: String, credentials: Credentials = Credentials.Password(USERNAME, PASSWORD)) =
        SubsonicClient(ServerAddress.of(address), credentials, clientName = "TestApp")

    /** Answers with [answer], makes [call], and checks that it asked [endpoint] with exactly [params] beside the login. */
    protected fun <T> asked(
        endpoint: String,
        vararg params: Pair<String, String>,
        answer: String = "ok",
        call: suspend SubsonicClient.() -> T,
    ): T {
        server.answer(answer)
        val result = runBlocking { client.call() }
        val request = server.requests.last()
        assertEquals(endpoint, request.endpoint)
        assertEquals(params.toList(), request.ownParams())
        return result
    }

    protected fun MockSubsonicServer.Request.ownParams(): List<Pair<String, String>> =
        params.entries().filterNot { it.key in EVERY_CALL }.flatMap { (name, values) -> values.map { name to it } }

    protected inline fun <reified E : SubsonicException> failure(crossinline call: suspend () -> Unit): E {
        val error = runCatching { runBlocking { call() } }.exceptionOrNull()
        return error as? E ?: throw AssertionError("expected ${E::class.simpleName}, got $error", error)
    }

    companion object {
        const val USERNAME = "ayla"
        const val PASSWORD = "not-a-real-password"
        val EVERY_CALL = setOf("u", "t", "s", "v", "c", "f")
    }
}
