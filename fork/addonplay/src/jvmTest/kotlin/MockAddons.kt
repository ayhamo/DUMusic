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
package org.simpmusic.fork.addonplay

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.CopyOnWriteArrayList

/** Made-up addons behind an ordinary OkHttp client: every request is answered here and none leaves the computer. */
internal class MockAddons : Interceptor {
    val asked = CopyOnWriteArrayList<Request>()
    private val routes = CopyOnWriteArrayList<Pair<String, (Request) -> Pair<String, ByteArray>?>>()
    val client: OkHttpClient = OkHttpClient.Builder().addInterceptor(this).build()

    /** The latest route whose text the address holds answers; null is "not found". */
    fun on(part: String, answer: (Request) -> Pair<String, ByteArray>?) {
        routes.add(0, part to answer)
    }

    fun json(part: String, text: String) = on(part) { "application/json" to text.toByteArray() }

    fun count(part: String) = asked.count { part in it.url.toString() }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        asked += request
        val answer = routes.firstOrNull { it.first in request.url.toString() }?.second?.invoke(request)
        val body = answer?.second ?: ByteArray(0)
        val range = request.header("Range")?.removePrefix("bytes=")?.split('-')
        val from = range?.get(0)?.toIntOrNull() ?: 0
        val to = range?.getOrNull(1)?.toIntOrNull()?.coerceAtMost(body.size - 1) ?: (body.size - 1)
        val part = if (range == null) body else body.copyOfRange(from.coerceAtMost(body.size), (to + 1).coerceAtLeast(from))
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(if (answer == null) 404 else if (range == null) 200 else 206)
            .message("")
            .apply { if (range != null) header("Content-Range", "bytes $from-$to/${body.size}") }
            .body(part.toResponseBody((answer?.first ?: "text/plain").toMediaType()))
            .build()
    }
}
