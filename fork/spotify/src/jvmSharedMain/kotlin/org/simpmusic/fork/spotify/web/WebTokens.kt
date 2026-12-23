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

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.simpmusic.fork.spotify.Time

data class WebToken(val value: String, val expiresAtMs: Long)

/** SimpMusic's saved Spotify sign-in: its DataStore and `core/service/spotify`. The README shows the adapter. */
interface WebSignIn {
    suspend fun savedLogin(): WebToken?

    /** A new token from the saved `sp_dc`, saved as well. Null when signed out or when Spotify gave an anonymous one. */
    suspend fun newLogin(): WebToken?

    suspend fun savedClient(): WebToken?

    /** Null when Spotify gave none; requests are then sent without it. */
    suspend fun newClient(): WebToken?
}

/** The tokens the web player sends, renewed one at a time when they run out or are refused. */
internal class WebTokens(private val signIn: WebSignIn, private val time: Time) {
    class Pair(val login: String, val client: String?)

    private val renewing = Mutex()

    /** [refused] is a login token Spotify just turned down: it isn't used again, however long it claims to last. */
    suspend fun get(refused: String? = null): Pair? = renewing.withLock {
        val login = signIn.savedLogin()?.takeIf { it.isFresh() && it.value != refused } ?: signIn.newLogin() ?: return null
        val client = signIn.savedClient()?.takeIf { it.isFresh() } ?: signIn.newClient()
        Pair(login.value, client?.value)
    }

    private fun WebToken.isFresh() = value.isNotEmpty() && expiresAtMs > time.now() + SPARE_MS

    private companion object {
        const val SPARE_MS = 30_000L
    }
}
