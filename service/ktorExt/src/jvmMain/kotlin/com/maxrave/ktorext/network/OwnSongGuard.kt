/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
