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
package org.simpmusic.fork.spotifyapp.signin

import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.spotify.model.response.spotify.ClientTokenResponse
import com.maxrave.spotify.model.response.spotify.PersonalTokenResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.web.WebSignIn
import org.simpmusic.fork.spotify.web.WebToken

/** The Spotify sign-in SimpMusic already keeps for lyrics and canvases. New tokens are saved where it looks for them. */
class SavedWebSignIn(
    private val store: DataStoreManager,
    private val askLogin: suspend (spdc: String) -> Result<PersonalTokenResponse>,
    private val askClient: suspend () -> Result<ClientTokenResponse>,
    private val now: () -> Long = System::currentTimeMillis,
) : WebSignIn {
    override suspend fun savedLogin(): WebToken? = token(store.spotifyPersonalToken.first(), store.spotifyPersonalTokenExpires.first())

    override suspend fun savedClient(): WebToken? = token(store.spotifyClientToken.first(), store.spotifyClientTokenExpires.first())

    override suspend fun newLogin(): WebToken? {
        val cookie = store.spdc.first()
        if (cookie.isEmpty()) return null
        val answer = askLogin(cookie).getOrElse {
            if (it is CancellationException) throw it
            // Without the message, which may quote the request.
            throw SpotifyException.Unavailable("sign-in: ${it.javaClass.simpleName}")
        }
        if (answer.isAnonymous || answer.accessToken.isEmpty()) return null
        // The user may have signed out, or in as someone else, while Spotify answered.
        if (store.spdc.first() != cookie) return null
        store.setSpotifyPersonalToken(answer.accessToken)
        store.setSpotifyPersonalTokenExpires(answer.accessTokenExpirationTimestampMs)
        return WebToken(answer.accessToken, answer.accessTokenExpirationTimestampMs)
    }

    override suspend fun newClient(): WebToken? {
        val granted = askClient().getOrElse { if (it is CancellationException) throw it else return null }.grantedToken
        val expires = now() + granted.expiresAfterSeconds * 1000L
        store.setSpotifyClientToken(granted.token)
        store.setSpotifyClientTokenExpires(expires)
        return WebToken(granted.token, expires)
    }

    private fun token(value: String, expiresAtMs: Long): WebToken? = value.takeIf { it.isNotEmpty() }?.let { WebToken(it, expiresAtMs) }
}
