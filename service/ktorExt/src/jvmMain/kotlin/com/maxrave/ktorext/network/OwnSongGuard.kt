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
package com.maxrave.ktorext.network

import com.maxrave.common.fork.holdsOwnKey
import okhttp3.Interceptor
import okhttp3.Request
import okhttp3.Response
import okio.Buffer
import java.io.IOException

// Keep this file identical to the other platform's copy.

class OwnSongLeakException : IOException("This is the user's own music, which no online service knows")

/**
 * The last line of defence for the user's own songs: whatever part of the app forgot to check, a request
 * that names one never leaves the device. Requests to this device itself are fine.
 */
object OwnSongGuard : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (request.url.host !in LOOPBACK && (holdsOwnKey(request.url.toString()) || holdsOwnKey(request.shortBody()))) {
            throw OwnSongLeakException()
        }
        return chain.proceed(request)
    }

    /** The body when it can be read twice and is no upload; else nothing. */
    private fun Request.shortBody(): String {
        val body = body ?: return ""
        if (body.isOneShot() || body.isDuplex() || body.contentLength() !in 1..MAX_BODY) return ""
        return Buffer().also(body::writeTo).readUtf8()
    }

    private val LOOPBACK = setOf("127.0.0.1", "localhost", "::1")
    private const val MAX_BODY = 2L * 1024 * 1024
}
