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
package org.simpmusic.fork.subsonic.http

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import org.simpmusic.fork.subsonic.address.ServerAddress
import org.simpmusic.fork.subsonic.error.SubsonicException
import org.simpmusic.fork.subsonic.error.toException
import org.simpmusic.fork.subsonic.json.SubsonicJson
import org.simpmusic.fork.subsonic.model.SubsonicResponse
import java.net.URI

internal class Answer(val status: Int, val location: String?, val body: String)

/** Turns an HTTP answer into a [SubsonicResponse], or into the exception that says what is wrong. */
internal class AnswerReader(private val address: ServerAddress, private val version: NegotiatedVersion) {
    fun read(endpoint: String, answer: Answer, secrets: List<String>): SubsonicResponse {
        checkStatus(endpoint, answer)
        val response = parse(answer.body)
        val server = ProtocolVersion.parse(response.version)
        if (server != null && server < ProtocolVersion.OLDEST) throw SubsonicException.ServerTooOld(response.version)
        if (response.status != "ok") {
            val error = response.error ?: throw SubsonicException.Refused(0, "Server refused the request")
            throw error.copy(message = error.message?.without(secrets)).toException(response.version)
        }
        version.learn(server ?: ProtocolVersion.OLDEST)
        return response
    }

    private fun checkStatus(endpoint: String, answer: Answer) {
        when (answer.status) {
            in 200..299 -> return
            in 300..399 -> throw redirect(answer.location)
            400 -> if (!address.isHttps && "https" in answer.body.lowercase()) throw SubsonicException.HttpsNeeded()
            401, 403 -> throw SubsonicException.WrongLogin("The server turned the login away (HTTP ${answer.status})")
            404, 405, 410, 501 ->
                throw if (version.isKnown) SubsonicException.NotSupported(endpoint) else SubsonicException.WrongPath()
        }
        if (answer.status >= 500 || answer.status == 408 || answer.status == 429) throw SubsonicException.ServerFailure(answer.status)
        throw SubsonicException.Refused(0, "Server refused the request (HTTP ${answer.status})")
    }

    private fun redirect(location: String?): SubsonicException {
        val from = URI(address.value)
        val target = runCatching { from.resolve(location.orEmpty()) }.getOrDefault(from)
        val sameHost = target.host.equals(from.host, ignoreCase = true)
        if (!address.isHttps && target.scheme == "https" && sameHost) return SubsonicException.HttpsNeeded()
        // Without the query, which can hold the login that was sent, and without anyone's user info.
        val port = if (target.port >= 0) ":${target.port}" else ""
        val path = target.rawPath.orEmpty().substringBefore("/rest/")
        return SubsonicException.Moved("${target.scheme}://${target.host}$port$path")
    }

    private fun parse(body: String): SubsonicResponse = try {
        val root = SubsonicJson.parseToJsonElement(body) as? JsonObject
        val response = root?.get("subsonic-response") as? JsonObject ?: throw SubsonicException.NotSubsonic()
        SubsonicJson.decodeFromJsonElement(SubsonicResponse.serializer(), response)
    } catch (e: SerializationException) {
        throw SubsonicException.NotSubsonic(e.javaClass.simpleName)
    }

    /** No server is known to repeat a login in its error text, but that text ends up on screens and in logs. */
    private fun String.without(secrets: List<String>): String =
        secrets.filter { it.isNotEmpty() }.fold(this) { text, secret -> text.replace(secret, "…") }
}
