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
package org.simpmusic.fork.sources.jellyfin

import okhttp3.OkHttpClient
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidContentException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.exception.SecureConnectionException
import org.jellyfin.sdk.api.client.exception.TimeoutException
import org.jellyfin.sdk.api.client.extensions.authenticationApi
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.api.AuthenticateUserByName
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.account.Secret
import org.simpmusic.fork.sources.http.statusFailure
import org.simpmusic.fork.sources.http.typeNames

/** Jellyfin's own Kotlin SDK on this app's connection. [token] is null only for signing in. */
internal fun jellyfinClient(http: OkHttpClient, address: String, deviceId: String, token: Secret?): ApiClient {
    val factory = OkHttpFactory(http)
    return factory.create(
        baseUrl = address,
        accessToken = token?.value,
        clientInfo = ClientInfo("SimpMusic", "1"),
        deviceInfo = DeviceInfo(deviceId, "SimpMusic"),
        // The SDK would follow redirects by itself, with the login.
        httpClientOptions = HttpClientOptions(followRedirects = false),
        socketConnectionFactory = factory,
    )
}

internal class JellyfinLogin(val userId: String, val token: Secret)

/** Exchanges the password for a token, which is all that is kept. */
internal suspend fun ApiClient.signIn(username: String, password: Secret): JellyfinLogin = translated {
    val answer = authenticationApi.authenticateUserByName(AuthenticateUserByName(username = username, pw = password.value)).content
    val user = answer.user
    val token = answer.accessToken
    if (user == null || token == null) throw SourceException(Problem.Server, "The server didn't complete the sign-in")
    JellyfinLogin(user.id.toString(), Secret(token))
}

/** What a player needs to load from the server: the token goes in a header, never in an address. */
internal fun ApiClient.loginHeaders(): Map<String, String> = mapOf(
    "Authorization" to AuthorizationHeaderBuilder.buildHeader(clientInfo.name, clientInfo.version, deviceInfo.id, deviceInfo.name, accessToken),
)

/** Runs [call] and gives the SDK's failures as a [SourceException]. */
internal inline fun <T> translated(call: () -> T): T = try {
    call()
} catch (e: InvalidStatusException) {
    throw statusFailure(e.status)
} catch (e: InvalidContentException) {
    throw SourceException(Problem.Server, "Something answered, but not a Jellyfin server this app knows. It needs Jellyfin 12 or newer", e.typeNames())
} catch (e: SecureConnectionException) {
    throw SourceException(Problem.Unreachable, "Couldn't make a secure (https) connection. If your server has no certificate, start the address with http://", e.typeNames())
} catch (e: TimeoutException) {
    throw SourceException(Problem.Unreachable, "The server didn't answer. Check the address and port, and that you're on its network", e.typeNames())
} catch (e: ApiClientException) {
    throw SourceException(Problem.Unreachable, "Couldn't connect. Check the address and port, and that the server is running", e.typeNames())
}
