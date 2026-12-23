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
package org.simpmusic.fork.sources.plex

import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.http.Web

/** What Plex wants to know about every app that asks something. */
internal fun plexHeaders(deviceId: String): Map<String, String> = mapOf(
    "Accept" to "application/json",
    "X-Plex-Product" to "SimpMusic",
    "X-Plex-Version" to "1",
    "X-Plex-Client-Identifier" to deviceId,
)

/** A Plex Media Server at [address]. */
internal class PlexClient(private val address: HttpUrl, deviceId: String, token: Secret, http: OkHttpClient) {
    private val web = Web(http)

    /** For a player too: the token goes in a header, never in an address. */
    val headers: Map<String, String> = plexHeaders(deviceId) + ("X-Plex-Token" to token.value)

    suspend fun get(path: String, params: Map<String, Any?> = emptyMap()): PlexContent =
        web.json(request(path, params), PlexAnswer.serializer()).content

    suspend fun call(path: String, params: Map<String, Any?>) = web.call(request(path, params))

    suspend fun post(path: String, params: Map<String, Any?>): PlexContent =
        web.json(request(path, params).newBuilder().post(EMPTY).build(), PlexAnswer.serializer()).content

    suspend fun put(path: String, params: Map<String, Any?>) = web.call(request(path, params).newBuilder().put(EMPTY).build())

    suspend fun delete(path: String) = web.call(request(path, emptyMap()).newBuilder().delete().build())

    /** [path] as the server names its own things, `/library/parts/1/2/file.flac`. It stays on this server whatever it holds. */
    fun url(path: String, params: Map<String, Any?> = emptyMap()): HttpUrl {
        val url = address.newBuilder().addEncodedPathSegments(path.trimStart('/').substringBefore('?'))
        params.forEach { (name, value) -> if (value != null) url.addQueryParameter(name, value.toString()) }
        return url.build()
    }

    private fun request(path: String, params: Map<String, Any?>): Request =
        Request.Builder().url(url(path, params)).apply { headers.forEach { (name, value) -> header(name, value) } }.build()

    private companion object {
        val EMPTY = ByteArray(0).toRequestBody()
    }
}
