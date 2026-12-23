/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.developer

import io.ktor.http.parseQueryString
import io.ktor.http.parametersOf
import io.ktor.http.formUrlEncode
import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * One attempt to connect, by OAuth with PKCE, so no client secret is needed.
 *
 * Open [address] in the browser, then hand the answer to [codeIn]. Keep it while the browser is open: Android may stop
 * the app meanwhile. It is secret until used.
 */
@Serializable
class ConnectionRequest private constructor(val clientId: String, internal val verifier: String, private val state: String) {
    val address: String
        get() = "https://accounts.spotify.com/authorize?" + parametersOf(
            "client_id" to listOf(clientId),
            "response_type" to listOf("code"),
            "redirect_uri" to listOf(REDIRECT),
            "code_challenge_method" to listOf("S256"),
            "code_challenge" to listOf(challenge(verifier)),
            "state" to listOf(state),
            "scope" to listOf(Scopes.joinToString(" ")),
        ).formUrlEncode()

    sealed interface Answer {
        class Code(val code: String) : Answer
        class Refused(val reason: String) : Answer

        /** Another page called the redirect address. Keep waiting. */
        data object NotOurs : Answer
    }

    /** Reads the query of the address Spotify sent the browser back to. */
    fun codeIn(query: String): Answer {
        val answer = parseQueryString(query.removePrefix("?"))
        val sameState = MessageDigest.isEqual(answer["state"].orEmpty().toByteArray(), state.toByteArray())
        if (!sameState) return Answer.NotOurs
        answer["error"]?.let { return Answer.Refused(it) }
        return answer["code"]?.takeIf { it.isNotBlank() }?.let { Answer.Code(it) } ?: Answer.Refused("no code")
    }

    companion object {
        const val PORT = 43827

        /** What the user enters in Spotify's dashboard, exactly. The dashboard refuses 127.0.0.1 without a port. */
        const val REDIRECT = "http://127.0.0.1:$PORT/callback"

        private val Scopes = listOf(
            "playlist-read-private",
            "playlist-read-collaborative",
            "playlist-modify-private",
            "playlist-modify-public",
            "user-library-read",
            "user-library-modify",
        )
        private val ClientId = Regex("[0-9a-fA-F]{32}")
        private val random = SecureRandom()

        fun isClientId(text: String): Boolean = ClientId.matches(text.trim())

        fun create(clientId: String): ConnectionRequest {
            require(isClientId(clientId)) { "A Client ID has 32 letters and digits" }
            return ConnectionRequest(clientId.trim(), verifier = randomText(48), state = randomText(16))
        }

        internal fun challenge(verifier: String): String =
            base64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

        private fun randomText(bytes: Int) = base64(ByteArray(bytes).also(random::nextBytes))

        private fun base64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}
