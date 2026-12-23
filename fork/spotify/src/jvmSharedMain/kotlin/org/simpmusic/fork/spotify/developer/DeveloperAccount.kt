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
package org.simpmusic.fork.spotify.developer

import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.content.TextContent
import io.ktor.http.formUrlEncode
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.http.Call
import org.simpmusic.fork.spotify.http.Reply
import org.simpmusic.fork.spotify.http.Service
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.http.SpotifyHttp
import org.simpmusic.fork.spotify.http.long
import org.simpmusic.fork.spotify.http.obj
import org.simpmusic.fork.spotify.http.parseObject
import org.simpmusic.fork.spotify.http.text

/**
 * The user's Spotify account through their own developer app, which is the only way Spotify allows changes. Since
 * February 2026 such an app works for its owner and 5 named users, and only while the owner has Premium.
 */
class DeveloperAccount(
    private val http: SpotifyHttp,
    private val store: ConnectionStore,
    private val time: Time = Time(),
    private val tokenUrl: String = "https://accounts.spotify.com/api/token",
    private val apiUrl: String = "https://api.spotify.com/v1",
) {
    private val renewing = Mutex()

    suspend fun connection(): Connection? = store.load()

    /** Nothing is saved unless Spotify also tells whose account it is, so a failed attempt keeps the old connection. */
    suspend fun connect(request: ConnectionRequest, code: String): Connection = renewing.withLock {
        val tokens = tokens(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to ConnectionRequest.REDIRECT,
            "client_id" to request.clientId,
            "code_verifier" to request.verifier,
        )
        val refresh = tokens.refresh ?: throw SpotifyException.UnknownAnswer("no refresh token")
        val user = parseObject(read(http.send(apiCall(HttpMethod.Get, "$apiUrl/me", tokens.access, null))))
        val id = user.text("id") ?: throw SpotifyException.UnknownAnswer("no user id")
        Connection(request.clientId, tokens.access, refresh, tokens.expiresAtMs, id, user.text("display_name") ?: id)
            .also { store.save(it) }
    }

    suspend fun disconnect() = renewing.withLock { store.save(null) }

    /** [pathOrPage] is a path, or the whole address of a next page, which must be on Spotify's API too. */
    internal suspend fun send(method: HttpMethod, pathOrPage: String, json: String? = null): String {
        val url = if (pathOrPage.startsWith("/")) apiUrl + pathOrPage else pathOrPage
        if (!url.startsWith("$apiUrl/")) throw SpotifyException.UnknownAnswer("a page on another server")
        val token = token(refused = null)
        val reply = http.send(apiCall(method, url, token, json))
        if (reply.status != 401) return read(reply)
        val second = http.send(apiCall(method, url, token(refused = token), json))
        if (second.status == 401) throw SpotifyException.AccessTaken("HTTP 401")
        return read(second)
    }

    private fun apiCall(method: HttpMethod, url: String, token: String, json: String?) =
        Call(Service.Developer, method, url, mapOf("Authorization" to "Bearer $token"), json?.let(SpotifyHttp::json))

    private fun read(reply: Reply): String = when (reply.status) {
        in 200..299 -> reply.body
        401 -> throw SpotifyException.AccessTaken("HTTP 401")
        403 -> throw SpotifyException.Refused(errorMessage(reply.body) ?: "HTTP 403")
        404 -> throw SpotifyException.NotFound()
        else -> throw SpotifyException.UnknownAnswer("HTTP ${reply.status}")
    }

    private fun errorMessage(body: String): String? = try {
        parseObject(body).obj("error")?.text("message")
    } catch (_: SpotifyException) {
        null
    }

    private suspend fun token(refused: String?): String = renewing.withLock {
        val connection = store.load() ?: throw SpotifyException.NotSignedIn()
        if (connection.ended) throw SpotifyException.AccessTaken("earlier")
        if (connection.accessToken != refused && connection.expiresAtMs > time.now() + SPARE_MS) return connection.accessToken
        // Spotify may replace the refresh token in its answer, so once asked, the answer has to be saved.
        withContext(NonCancellable) {
            val fresh = try {
                tokens("grant_type" to "refresh_token", "refresh_token" to connection.refreshToken, "client_id" to connection.clientId)
            } catch (e: SpotifyException.AccessTaken) {
                store.save(connection.copy(ended = true))
                throw e
            }
            store.save(
                connection.copy(
                    accessToken = fresh.access,
                    refreshToken = fresh.refresh ?: connection.refreshToken,
                    expiresAtMs = fresh.expiresAtMs,
                ),
            )
            fresh.access
        }
    }

    private class Tokens(val access: String, val refresh: String?, val expiresAtMs: Long)

    private suspend fun tokens(vararg form: Pair<String, String>): Tokens {
        val body = TextContent(form.toList().formUrlEncode(), ContentType.Application.FormUrlEncoded)
        val reply = http.send(Call(Service.Accounts, HttpMethod.Post, tokenUrl, body = body))
        if (reply.status !in 200..299) {
            val error = runCatching { parseObject(reply.body).text("error") }.getOrNull()
            throw if (error in EndedErrors) SpotifyException.AccessTaken(error!!) else SpotifyException.Refused(error ?: "HTTP ${reply.status}")
        }
        val answer = parseObject(reply.body)
        return Tokens(
            answer.text("access_token") ?: throw SpotifyException.UnknownAnswer("no access token"),
            answer.text("refresh_token"),
            time.now() + (answer.long("expires_in") ?: 3600) * 1000,
        )
    }

    private companion object {
        const val SPARE_MS = 60_000L

        /** The access was taken back, or the developer app is gone. */
        val EndedErrors = setOf("invalid_grant", "invalid_client", "unauthorized_client")
    }
}
