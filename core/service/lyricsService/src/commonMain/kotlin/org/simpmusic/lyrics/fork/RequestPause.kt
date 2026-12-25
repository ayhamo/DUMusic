/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.fromHttpToGmtDate
import kotlin.concurrent.Volatile
import kotlin.random.Random
import kotlin.time.Clock

/** Says nothing about whether the song has lyrics: the service was not asked, or refused to look. */
class TooManyRequestsException(
    waitMs: Long,
) : Exception("Too many requests, the next one in ${waitMs / 1000} s")

/** Leaves a service alone for as long as it asks once it answered 429. One for all requests to that service. */
internal class RequestPause(
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    private val extraMs: () -> Long = { Random.nextLong(MAX_EXTRA_MS) },
) {
    @Volatile
    private var until = 0L

    /** [request], unless the service asked for quiet. Throws [TooManyRequestsException] when it did, or does now. */
    suspend fun ask(request: suspend () -> HttpResponse): HttpResponse {
        check()
        return request().also { answered(it.status.value, it.headers[HttpHeaders.RetryAfter]) }
    }

    fun check() {
        val left = until - now()
        if (left > 0) throw TooManyRequestsException(left)
    }

    fun answered(
        status: Int,
        retryAfter: String?,
    ) {
        if (status != TOO_MANY_REQUESTS) return
        // The extra keeps every app that was refused together from coming back together.
        val wait = (asked(retryAfter) ?: DEFAULT_MS).coerceIn(0, MAX_MS) + extraMs()
        until = maxOf(until, now() + wait)
        throw TooManyRequestsException(wait)
    }

    /** Retry-After is a number of seconds or a date. */
    private fun asked(retryAfter: String?): Long? {
        val text = retryAfter?.trim().orEmpty()
        return text.toLongOrNull()?.coerceIn(0, MAX_MS / 1000)?.times(1000)
            ?: runCatching { text.fromHttpToGmtDate().timestamp - now() }.getOrNull()
    }

    private companion object {
        const val TOO_MANY_REQUESTS = 429
        const val DEFAULT_MS = 60_000L
        const val MAX_MS = 3_600_000L
        const val MAX_EXTRA_MS = 10_000L
    }
}
