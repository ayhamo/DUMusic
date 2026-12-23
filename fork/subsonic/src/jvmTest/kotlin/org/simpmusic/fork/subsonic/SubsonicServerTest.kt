/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
