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
package org.simpmusic.fork.subsonic.error

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import org.simpmusic.fork.subsonic.address.ServerAddress
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLPeerUnverifiedException

/** What a request to [address] that got no answer failed of. */
internal fun networkFailure(error: Throwable, address: ServerAddress): SubsonicException {
    val chain = error.withCauses()
    val detail = chain.map { it.javaClass.simpleName }.distinct().joinToString(" < ")
    fun has(test: (Throwable) -> Boolean) = chain.any(test)
    return when {
        has { it.message.orEmpty().contains("CLEARTEXT", ignoreCase = true) } -> SubsonicException.PlainHttpBlocked(detail)
        has { it is UnknownHostException } -> SubsonicException.ServerNotFound(address.host, detail)
        has { it is CertificateException || it is SSLPeerUnverifiedException } -> SubsonicException.UntrustedCertificate(detail)
        has { it is SSLException } -> SubsonicException.NoSecureConnection(detail)
        address.isHttps && has { it is SocketTimeoutException && it.duringHandshake() } -> SubsonicException.NoSecureConnection(detail)
        // Before ConnectException, which Ktor's connect timeout is a kind of.
        has { it is SocketTimeoutException || it is ConnectTimeoutException || it is HttpRequestTimeoutException } ->
            SubsonicException.Timeout(detail)
        has { it is ConnectException || it is NoRouteToHostException } -> SubsonicException.NothingAnswered(address.host, detail)
        else -> SubsonicException.ConnectionFailed(detail)
    }
}

/** Suppressed ones too: OkHttp retries a failed handshake and keeps its error only as suppressed. */
private fun Throwable.withCauses(): List<Throwable> = buildList {
    fun walk(error: Throwable) {
        if (size >= MAX_CAUSES || any { it === error }) return
        add(error)
        error.cause?.let(::walk)
        error.suppressed.forEach(::walk)
    }
    walk(this@withCauses)
}

/** A plain-http server may never answer a TLS greeting, which then ends as a read timeout and not as an SSL error. */
private fun Throwable.duringHandshake(): Boolean = stackTrace.any { frame ->
    frame.className.startsWith("sun.security.ssl.") ||
        frame.className.contains("conscrypt", ignoreCase = true) ||
        frame.methodName == "startHandshake"
}

private const val MAX_CAUSES = 24
