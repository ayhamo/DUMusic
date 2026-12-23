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
package org.simpmusic.fork.sources.emby

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.http.Web

/** Emby's web API at [address]. [token] is null only for signing in. */
internal class EmbyClient(private val address: HttpUrl, val deviceId: String, private val token: Secret?, http: OkHttpClient) {
    private val web = Web(http)

    /** For a player too: the token goes in a header, never in an address. */
    val headers: Map<String, String> = buildMap {
        put("X-Emby-Authorization", """Emby Client="SimpMusic", Device="SimpMusic", DeviceId="$deviceId", Version="1"""")
        token?.let { put("X-Emby-Token", it.value) }
    }

    /** Exchanges the password for a token, which is all that is kept. */
    suspend fun signIn(username: String, password: Secret): EmbyLogin {
        val login = buildJsonObject {
            put("Username", username)
            put("Pw", password.value)
        }
        val body = login.toString().toRequestBody("application/json".toMediaType())
        return web.json(request(url("Users/AuthenticateByName")).post(body).build(), EmbyLogin.serializer())
    }

    suspend fun item(path: String): EmbyItem = web.json(request(url(path)).build(), EmbyItem.serializer())

    suspend fun list(path: String, params: Map<String, Any?>): EmbyList = web.json(request(url(path, params)).build(), EmbyList.serializer())

    suspend fun post(path: String, params: Map<String, Any?> = emptyMap()) = web.call(request(url(path, params)).post(EMPTY).build())

    /** Makes something and gives what it is known by from now on. */
    suspend fun create(path: String, params: Map<String, Any?>): EmbyItem =
        web.json(request(url(path, params)).post(EMPTY).build(), EmbyItem.serializer())

    suspend fun delete(path: String, params: Map<String, Any?> = emptyMap()) = web.call(request(url(path, params)).delete().build())

    /** [path] may hold ids from a stored key, so it can't leave its place: each part is encoded. */
    fun url(path: String, params: Map<String, Any?> = emptyMap()): HttpUrl {
        val url = address.newBuilder().addPathSegment("emby")
        path.split('/').forEach(url::addPathSegment)
        params.forEach { (name, value) -> if (value != null) url.addQueryParameter(name, value.toString()) }
        return url.build()
    }

    private fun request(url: HttpUrl) = Request.Builder().url(url).apply { headers.forEach { (name, value) -> header(name, value) } }

    private companion object {
        val EMPTY: RequestBody = ByteArray(0).toRequestBody()
    }
}
