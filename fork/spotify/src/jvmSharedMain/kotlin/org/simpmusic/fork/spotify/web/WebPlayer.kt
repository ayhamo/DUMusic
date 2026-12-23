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
package org.simpmusic.fork.spotify.web

import io.ktor.http.HttpMethod
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.http.Call
import org.simpmusic.fork.spotify.http.Reply
import org.simpmusic.fork.spotify.http.Service
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.http.SpotifyHttp
import org.simpmusic.fork.spotify.http.objects
import org.simpmusic.fork.spotify.http.parseObject
import org.simpmusic.fork.spotify.http.text

/** Asks Spotify what its own web player asks, as the signed-in user. */
class WebPlayer(
    private val http: SpotifyHttp,
    signIn: WebSignIn,
    time: Time = Time(),
    private val queryUrl: String = "https://api-partner.spotify.com/pathfinder/v2/query",
    private val apiUrl: String = "https://api.spotify.com/v1",
) {
    private val tokens = WebTokens(signIn, time)

    /** One of the web player's stored queries. */
    internal suspend fun query(query: StoredQuery, variables: JsonObject): JsonObject {
        val body = buildJsonObject {
            put("variables", variables)
            put("operationName", query.operation)
            putJsonObject("extensions") {
                putJsonObject("persistedQuery") {
                    put("version", 1)
                    put("sha256Hash", query.hash)
                }
            }
        }
        val answer = signedIn { headers ->
            Call(Service.Web, HttpMethod.Post, queryUrl, headers, SpotifyHttp.json(body.toString()), repeatable = true)
        }
        val error = answer.objects("errors").firstOrNull()
        if (error != null && answer["data"] !is JsonObject) {
            throw SpotifyException.UnknownAnswer("${query.operation}: ${error.text("message") ?: "error"}")
        }
        return answer
    }

    /** Spotify's public API with the web player's token. It often answers "too many requests", so it has its own pace. */
    internal suspend fun api(path: String): JsonObject = signedIn { Call(Service.Mixes, HttpMethod.Get, apiUrl + path, it) }

    private suspend fun signedIn(call: (Map<String, String>) -> Call): JsonObject {
        val first = tokens.get() ?: throw SpotifyException.NotSignedIn()
        var reply = http.send(call(headers(first)))
        if (reply.status == 401) {
            val second = tokens.get(refused = first.login) ?: throw SpotifyException.NotSignedIn()
            reply = http.send(call(headers(second)))
        }
        return read(reply)
    }

    private fun read(reply: Reply): JsonObject = when (reply.status) {
        in 200..299 -> parseObject(reply.body)
        401 -> throw SpotifyException.NotSignedIn()
        403 -> throw SpotifyException.Refused("HTTP 403")
        404 -> throw SpotifyException.NotFound()
        else -> throw SpotifyException.UnknownAnswer("HTTP ${reply.status}")
    }

    private fun headers(tokens: WebTokens.Pair): Map<String, String> = buildMap {
        put("Authorization", "Bearer ${tokens.login}")
        tokens.client?.let { put("Client-Token", it) }
        put("Accept", "application/json")
        put("App-Platform", "WebPlayer")
        put("Origin", "https://open.spotify.com")
        put("Referer", "https://open.spotify.com/")
        put("User-Agent", USER_AGENT)
    }

    private companion object {
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/122.0.0.0 Safari/537.36"
    }
}
