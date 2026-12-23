/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
