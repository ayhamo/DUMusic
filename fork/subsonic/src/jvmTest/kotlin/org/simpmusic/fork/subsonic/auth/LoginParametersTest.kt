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
package org.simpmusic.fork.subsonic.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class LoginParametersTest {
    @Test
    fun `the token is Subsonic's documented example`() {
        val login = TokenLogin("joe", "sesame", newSalt = { "c19b2d" })
        assertEquals(listOf("u" to "joe", "t" to "26719a1196d2a940705a59634eb18eab", "s" to "c19b2d"), login.create())
    }

    @Test
    fun `every request gets a new salt, and never the password`() {
        val login = LoginParameters.of(Credentials.Password("joe", "sesame"))
        val first = login.create()
        assertNotEquals(first, login.create())
        assertFalse(first.any { "sesame" in it.second })
    }

    @Test
    fun `an API key goes alone, without a username`() {
        assertEquals(listOf("apiKey" to "k-123"), LoginParameters.of(Credentials.ApiKey("k-123")).create())
    }

    @Test
    fun `credentials don't print their secret`() {
        assertEquals("Password(username=joe)", Credentials.Password("joe", "sesame").toString())
        assertEquals("ApiKey", Credentials.ApiKey("k-123").toString())
    }
}
