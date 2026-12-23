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
