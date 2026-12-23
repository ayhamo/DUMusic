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

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.http.Web
import org.simpmusic.fork.sources.http.forSources

/** A server of the account. [token] is for it alone and is what to add it with; [addresses] are best first. */
class PlexServer(val name: String, val addresses: List<String>, val token: Secret)

/**
 * Signs in to Plex the way Plex wants apps to: the user does it on plex.tv, in the browser, so the app
 * never sees the password. Open [Attempt.page], ask [token] every few seconds until it isn't null, then
 * let the user pick one of [servers]. This is the only part that talks to plex.tv.
 */
class PlexSignIn(http: OkHttpClient, private val deviceId: String, private val plexTv: HttpUrl = "https://plex.tv/".toHttpUrl()) {
    class Attempt internal constructor(internal val id: Long, internal val code: String, val page: String)

    private val web = Web(http.forSources())

    suspend fun start(): Attempt {
        val pin = web.json(request("api/v2/pins").post(FormBody.Builder().add("strong", "true").build()).build(), Pin.serializer())
        val page = "https://app.plex.tv/auth".toHttpUrl().newBuilder()
            .addQueryParameter("clientID", deviceId)
            .addQueryParameter("code", pin.code)
            .addQueryParameter("context[device][product]", "SimpMusic")
            .build()
        // The page wants its parameters behind "#?", where a browser doesn't send them on.
        return Attempt(pin.id, pin.code, "https://app.plex.tv/auth#?${page.encodedQuery}")
    }

    /** Null as long as the user hasn't finished. */
    suspend fun token(attempt: Attempt): Secret? =
        web.json(request("api/v2/pins/${attempt.id}", "code" to attempt.code).build(), Pin.serializer()).authToken?.ifEmpty { null }?.let(::Secret)

    /** The account's own servers and those shared with it, local addresses first and Plex's slow relay last. */
    suspend fun servers(token: Secret): List<PlexServer> {
        val request = request("api/v2/resources", "includeHttps" to "1", "includeRelay" to "1").header("X-Plex-Token", token.value).build()
        return web.json(request, ListSerializer(Resource.serializer()))
            .filter { "server" in it.provides.split(',') && it.accessToken != null }
            .map { server ->
                val addresses = server.connections.sortedBy { if (it.relay) 2 else if (it.local) 0 else 1 }.map { it.uri }
                PlexServer(server.name, addresses, Secret(server.accessToken!!))
            }
    }

    private fun request(path: String, vararg params: Pair<String, String>): Request.Builder {
        val url = plexTv.newBuilder().addPathSegments(path)
        params.forEach { (name, value) -> url.addQueryParameter(name, value) }
        return Request.Builder().url(url.build()).apply { plexHeaders(deviceId).forEach { (name, value) -> header(name, value) } }
    }

    @Serializable
    private class Pin(val id: Long, val code: String, val authToken: String? = null)

    @Serializable
    private class Resource(
        val name: String = "",
        val provides: String = "",
        val accessToken: String? = null,
        val connections: List<Connection> = emptyList(),
    )

    @Serializable
    private class Connection(val uri: String, val local: Boolean = false, val relay: Boolean = false)
}
