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
package org.simpmusic.fork.spotifyapp

import com.maxrave.spotify.model.response.spotify.ClientTokenResponse
import com.maxrave.spotify.model.response.spotify.PersonalTokenResponse
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.web.WebToken
import org.simpmusic.fork.spotifyapp.signin.SavedWebSignIn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SignInTest {
    private val settings = TestSettings()
    private var login: () -> Result<PersonalTokenResponse> = { Result.success(PersonalTokenResponse("new", 5_000)) }
    private var client = Result.failure<ClientTokenResponse>(Exception())
    private val signIn = SavedWebSignIn(settings.manager, { login() }, { client }, now = { 1_000 })

    @Test
    fun `a new token is saved where SimpMusic keeps it`(): Unit = runBlocking {
        assertNull(signIn.savedLogin())
        assertNull(signIn.newLogin(), "signed out")
        settings["Spdc"] = "cookie"
        assertEquals(WebToken("new", 5_000), signIn.newLogin())
        assertEquals(WebToken("new", 5_000), signIn.savedLogin())
    }

    @Test
    fun `an anonymous token means signed out, a failure does not`(): Unit = runBlocking {
        settings["Spdc"] = "cookie"
        login = { Result.success(PersonalTokenResponse("guest", 5_000, isAnonymous = true)) }
        assertNull(signIn.newLogin())
        login = { Result.failure(IllegalStateException("cookie in a message")) }
        val error = assertFailsWith<SpotifyException.Unavailable> { signIn.newLogin() }
        assertFalse("cookie" in error.message.orEmpty())
        assertNull(signIn.savedLogin())
    }

    @Test
    fun `signing out while Spotify answers saves nothing`(): Unit = runBlocking {
        settings["Spdc"] = "cookie"
        login = { settings["Spdc"] = ""; Result.success(PersonalTokenResponse("new", 5_000)) }
        assertNull(signIn.newLogin())
        assertNull(signIn.savedLogin())
    }

    @Test
    fun `the client token is optional and lasts as long as it says`(): Unit = runBlocking {
        assertNull(signIn.newClient())
        client = Result.success(ClientTokenResponse("", ClientTokenResponse.GrantedToken("c", 60, 30, emptyList())))
        assertEquals(WebToken("c", 61_000), signIn.newClient())
        assertEquals(WebToken("c", 61_000), signIn.savedClient())
    }

    @Test
    fun `the switches start off and need a sign-in`(): Unit = runBlocking {
        val options = SpotifyOptions(settings.manager)
        assertFalse(options.playlists.first() || options.mixes.first())
        options.setPlaylists(true)
        assertFalse(options.playlists.first(), "signed out")
        settings["Spdc"] = "cookie"
        assertTrue(options.playlists.first())
        assertFalse(options.mixes.first())
    }
}
