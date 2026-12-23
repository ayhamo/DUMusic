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
package org.simpmusic.fork.sources.http

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.Dispatcher
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.subsonic.address.ServerAddress
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

/** The connection every server source shares: the app's own (proxy, DNS), with limits that fit a home server. */
internal fun OkHttpClient.forSources(): OkHttpClient = newBuilder()
    .dispatcher(Dispatcher())
    .connectTimeout(10, TimeUnit.SECONDS)
    .readTimeout(30, TimeUnit.SECONDS)
    .followRedirects(false) // the login must not follow to wherever a redirect points
    .followSslRedirects(false)
    .build()

/** Sends requests and turns whatever goes wrong into a [SourceException] that quotes no address and no login. */
internal class Web(private val client: OkHttpClient) {
    /** Blocks. The answer is a good one, or has the status [alsoFine]; the caller closes it. */
    fun send(request: Request, alsoFine: Int? = null): Response {
        val response = try {
            client.newCall(request).execute()
        } catch (e: IOException) {
            throw networkFailure(e)
        }
        if (!response.isSuccessful && response.code != alsoFine) response.use { throw statusFailure(it.code) }
        return response
    }

    /** The answer's text, which may not be longer than [limit]. */
    fun text(request: Request, limit: Long = MAX_TEXT): String = send(request).use { response ->
        try {
            val source = response.body.source()
            if (source.request(limit + 1)) throw SourceException(Problem.Server, "The server's answer is too long")
            source.readUtf8()
        } catch (e: IOException) {
            throw if (e is SourceException) e else networkFailure(e)
        }
    }

    suspend fun <T> json(request: Request, type: DeserializationStrategy<T>): T {
        val text = runInterruptible(Dispatchers.IO) { text(request) }
        return try {
            JSON.decodeFromString(type, text)
        } catch (_: SerializationException) {
            throw SourceException(Problem.Server, "Something answered at that address, but not the right kind of server")
        }
    }

    suspend fun call(request: Request) {
        runInterruptible(Dispatchers.IO) { send(request).close() }
    }

    private companion object {
        const val MAX_TEXT = 64L * 1024 * 1024
        val JSON = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true // Plex writes some numbers with quotes and some without
        }
    }
}

internal fun networkFailure(e: IOException): SourceException {
    if (e is SourceException) return e
    val message = when (e) {
        is UnknownHostException -> "Can't find that server. Check the address, or use the server's IP"
        is SSLException -> "Couldn't make a secure (https) connection. If your server has no certificate, start the address with http://"
        is SocketTimeoutException -> "The server didn't answer in time. Check the address, and that you're on its network"
        else -> "Couldn't connect. Check the address and port, and that the server is running"
    }
    return SourceException(Problem.Unreachable, message, e.typeNames())
}

internal fun statusFailure(status: Int): SourceException = when (status) {
    401 -> SourceException(Problem.Login, "The server doesn't accept this login. Sign in again")
    403 -> SourceException(Problem.NotAllowed, "This account isn't allowed to do that")
    404, 410 -> SourceException(Problem.NotFound, "The server doesn't have that")
    in 300..399 -> SourceException(Problem.Address, "That address leads on to another one. Use that one, often the same with https://")
    else -> SourceException(Problem.Server, "The server had an error (HTTP $status). Try again in a moment", status = status)
}

/** Only the types: the messages can quote an address, and with it a login. */
internal fun Throwable.typeNames(): String =
    generateSequence(this) { it.cause }.take(5).joinToString(" < ") { it.javaClass.simpleName }

/** The address someone typed for a server. [webPages] are the ends its own web page adds, such as `/web/index.html`. */
internal fun webAddress(typed: String, vararg webPages: String): HttpUrl {
    val address = ServerAddress.parse(typed.trim().replace(" ", "%20"))
        ?: throw SourceException(Problem.Address, "That isn't a server address")
    val page = webPages.find { address.value.endsWith(it, ignoreCase = true) }
    return address.value.dropLast(page?.length ?: 0).trimEnd('/').plus("/").toHttpUrl()
}
