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
package org.simpmusic.fork.addons.net

import okhttp3.CookieJar
import okhttp3.Dns
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import java.io.IOException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * A client for opening a copy's links as long streams, by the same rules as every other addon request: each
 * redirect is judged before it is followed, a sign-in stays with its host, and no name may lead to this machine.
 *
 * @param plain a client without the app's own sign-ins.
 */
fun copyClient(plain: OkHttpClient): OkHttpClient = plain.newBuilder()
    .followRedirects(false)
    .followSslRedirects(false)
    .cookieJar(CookieJar.NO_COOKIES)
    .cache(null)
    .connectTimeout(20, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .callTimeout(0, TimeUnit.SECONDS)
    .dns(guarded(plain.dns))
    // First, so the app's own interceptors see every hop.
    .apply { interceptors().add(0, Interceptor(::follow)) }
    .build()

internal fun guarded(dns: Dns) = object : Dns {
    override fun lookup(hostname: String) = dns.lookup(hostname).also { found ->
        if (!Links.localTestServer && found.any { ThisMachine.holds(it) }) throw UnknownHostException(Links.THIS_MACHINE)
    }
}

private fun follow(chain: Interceptor.Chain): Response {
    var request = chain.request()
    repeat(MAX_REDIRECTS + 1) {
        Links.refusal(request.url.toString())?.let { throw IOException(it) }
        val response = chain.proceed(request)
        if (response.code !in REDIRECTS) return response
        val from = request.url
        val next = response.use { it.header("Location") }?.let(from::resolve) ?: throw IOException("redirected: no usable address")
        val sameHost = next.host == from.host && next.port == from.port && next.scheme == from.scheme
        request = request.newBuilder().url(next).apply { if (!sameHost) removeHeader("Authorization") }.build()
    }
    throw IOException("redirected too many times")
}

internal const val MAX_REDIRECTS = 5
internal val REDIRECTS = setOf(301, 302, 303, 307, 308)
