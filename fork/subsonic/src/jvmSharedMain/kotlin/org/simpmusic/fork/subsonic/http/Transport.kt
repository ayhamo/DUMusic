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

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.parameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.auth.LoginParameters
import org.simpmusic.fork.subsonic.error.networkFailure
import org.simpmusic.fork.subsonic.model.SubsonicResponse
import java.io.Closeable

/** Sends one call and gives back what the server answered. The only place that touches the network. */
internal class Transport(
    private val address: ServerAddress,
    private val login: LoginParameters,
    private val clientName: String,
    timeouts: Timeouts,
    engine: HttpClientEngine?,
) : Closeable {
    private val version = NegotiatedVersion()
    private val answers = AnswerReader(address, version)

    // Only an engine can be passed in, not a client: a client may carry a logger, which would write the login down.
    private val http: HttpClient = run {
        val setup: HttpClientConfig<*>.() -> Unit = {
            expectSuccess = false
            followRedirects = false // the login must not follow to wherever a redirect points
            install(HttpTimeout) {
                connectTimeoutMillis = timeouts.connectMillis
                socketTimeoutMillis = timeouts.readMillis
            }
        }
        if (engine == null) HttpClient(OkHttp, setup) else HttpClient(engine, setup)
    }

    suspend fun <T> call(endpoint: String, params: List<Param> = emptyList(), read: (SubsonicResponse) -> T): T =
        withContext(Dispatchers.IO) {
            val loginParams = login.create()
            val answer = try {
                send(endpoint, loginParams + common() + params).toAnswer()
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive() // cancelled by the caller: not a network failure
                throw networkFailure(e, address)
            }
            read(answers.read(endpoint, answer, secrets = loginParams.filterNot { it.first == "u" }.map { it.second }))
        }

    /** [url] with a login and the parameters every call has, for a player or image loader to open. */
    fun sign(url: String): String = url.withParams(login.create() + common())

    /** An address on this server without a login. */
    fun address(endpoint: String, params: List<Param>): String = address.endpoint(endpoint).withParams(params)

    override fun close() = http.close()

    private fun common(): List<Param> = params("v" to version.current, "c" to clientName, "f" to "json")

    /** By GET, which every server knows; by a form body (`formPost`) when the address would get too long for one. */
    private suspend fun send(endpoint: String, params: List<Param>): HttpResponse {
        val url = address.endpoint(endpoint)
        val full = url.withParams(params)
        if (full.length <= MAX_ADDRESS_LENGTH) return http.get(full)
        return http.submitForm(url, parameters { params.forEach { (name, value) -> append(name, value) } })
    }

    private suspend fun HttpResponse.toAnswer() = Answer(status.value, headers[HttpHeaders.Location], bodyAsText())

    private companion object {
        /** What a proxy commonly allows (nginx: an 8 KB line), with some room. */
        const val MAX_ADDRESS_LENGTH = 7_000
    }
}

data class Timeouts(val connectMillis: Long = 10_000, val readMillis: Long = 30_000)
