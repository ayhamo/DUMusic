/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.files

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resumeWithException

/** `execute` for a coroutine: when that is cancelled the call ends, and an answer that comes too late is closed. */
internal suspend fun Call.answer(): Response =
    suspendCancellableCoroutine { waiting ->
        waiting.invokeOnCancellation { this@answer.cancel() }
        Dispatchers.IO.asExecutor().execute {
            val answer =
                try {
                    this@answer.execute()
                } catch (e: Throwable) {
                    waiting.resumeWithException(e)
                    return@execute
                }
            waiting.resume(answer) { _, late, _ -> late.close() }
        }
    }

/**
 * For [work] that blocks its thread, which has to be one of [Dispatchers.IO]: the calls of the client it is given end
 * as soon as the coroutine is cancelled. One call at a time.
 */
internal suspend fun <T> OkHttpClient.stoppable(work: suspend (OkHttpClient) -> T): T {
    val job = currentCoroutineContext().job
    val running = AtomicReference<Call?>()
    val client =
        newBuilder()
            .apply {
                interceptors().add(
                    0,
                    Interceptor { chain ->
                        running.set(chain.call())
                        if (!job.isActive) chain.call().cancel()
                        chain.proceed(chain.request())
                    },
                )
            }.build()
    try {
        return coroutineScope {
            val watch =
                launch(start = CoroutineStart.UNDISPATCHED) {
                    try {
                        awaitCancellation()
                    } finally {
                        running.getAndSet(null)?.cancel()
                    }
                }
            val result = work(client)
            running.set(null)
            watch.cancel()
            result
        }
    } catch (e: IOException) {
        // A call that was ended this way fails like one whose connection broke.
        job.ensureActive()
        throw e
    }
}
