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

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.simpmusic.fork.spotify.DAY_MS
import org.simpmusic.fork.spotify.HOUR_MS
import org.simpmusic.fork.spotify.Time
import java.io.Closeable
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** Spotify's services. They limit requests separately, so one asking for a break doesn't stop the others. */
internal enum class Service { Web, Mixes, Developer, Accounts }

internal class Call(
    val service: Service,
    val method: HttpMethod,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val body: TextContent? = null,
    /** It only reads, so sending it twice does no harm. */
    val repeatable: Boolean = method == HttpMethod.Get,
)

internal class Reply(val status: Int, val body: String)

/**
 * Sends requests: spaced out, repeated with growing pauses when Spotify's server fails, silent while Spotify asks for a break.
 *
 * It takes an engine and not a client, because a client may carry a logger that would write the tokens down.
 */
class SpotifyHttp(engine: HttpClientEngine? = null, private val time: Time = Time()) : Closeable {
    private val pacers = ConcurrentHashMap<Service, RequestPacer>()

    private val http: HttpClient = run {
        val setup: HttpClientConfig<*>.() -> Unit = {
            expectSuccess = false
            followRedirects = false // tokens must not follow to wherever a redirect points
            install(HttpTimeout) {
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 30_000
            }
        }
        if (engine == null) HttpClient(OkHttp, setup) else HttpClient(engine, setup)
    }

    internal suspend fun send(call: Call): Reply {
        val pacer = pacers.getOrPut(call.service) { RequestPacer(time) }
        var failures = 0
        while (true) {
            pacer.awaitTurn()
            val outcome = attempt(call, pacer)
            if (outcome is Outcome.Answer) return outcome.reply
            failures++
            val problem = (outcome as Outcome.Failure).problem
            // A rate-limited request was not carried out, so it can always be sent again.
            val mayRepeat = call.repeatable || problem is SpotifyException.RateLimited
            if (!mayRepeat || failures > RETRIES) throw problem
            if (problem !is SpotifyException.RateLimited) time.pause(FIRST_PAUSE_MS shl (failures - 1))
        }
    }

    private sealed interface Outcome {
        class Answer(val reply: Reply) : Outcome
        class Failure(val problem: SpotifyException) : Outcome
    }

    private suspend fun attempt(call: Call, pacer: RequestPacer): Outcome = try {
        withContext(Dispatchers.IO) {
            val response = http.request(call.url) {
                method = call.method
                call.headers.forEach { (name, value) -> header(name, value) }
                call.body?.let { setBody(it) }
            }
            val reply = Reply(response.status.value, response.bodyAsText())
            when {
                reply.status == 429 -> {
                    val quota = "QUOTA_EXCEEDED" in reply.body
                    val until = time.now() + breakMs(response.headers[HttpHeaders.RetryAfter], quota)
                    pacer.quiet(until, quota)
                    Outcome.Failure(SpotifyException.RateLimited(until, quota))
                }
                reply.status >= 500 -> Outcome.Failure(SpotifyException.Unavailable("HTTP ${reply.status}"))
                else -> Outcome.Answer(reply)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        // Only the kind of failure: the message may quote the address.
        Outcome.Failure(SpotifyException.Unavailable(e.javaClass.simpleName))
    }

    override fun close() = http.close()

    internal companion object {
        const val RETRIES = 3
        const val FIRST_PAUSE_MS = 1_000L

        fun breakMs(retryAfter: String?, quota: Boolean): Long {
            val asked = retryAfter?.trim()?.toLongOrNull()?.times(1000)
            return (asked ?: if (quota) HOUR_MS else 60_000L).coerceIn(1_000L, DAY_MS)
        }

        fun json(text: String) = TextContent(text, ContentType.Application.Json)
    }
}
