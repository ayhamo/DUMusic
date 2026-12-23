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

import org.simpmusic.fork.subsonic.http.Param
import java.security.MessageDigest
import java.security.SecureRandom

/** The parameters that prove who is asking, made anew for every request. */
internal fun interface LoginParameters {
    fun create(): List<Param>

    companion object {
        /** Every name a login can travel under, for taking it out of an address again. */
        val NAMES = setOf("u", "p", "t", "s", "apiKey", "jwt")

        fun of(credentials: Credentials): LoginParameters = when (credentials) {
            is Credentials.Password -> TokenLogin(credentials.username, credentials.password)
            is Credentials.ApiKey -> LoginParameters { listOf("apiKey" to credentials.key) }
        }
    }
}

/** Subsonic's token login (1.13.0): `t` is md5(password + salt), so the password itself is never sent. */
internal class TokenLogin(
    private val username: String,
    private val password: String,
    private val newSalt: () -> String = ::randomSalt,
) : LoginParameters {
    override fun create(): List<Param> {
        val salt = newSalt()
        return listOf("u" to username, "t" to md5(password + salt), "s" to salt)
    }
}

private val random = SecureRandom()

private fun randomSalt(): String = ByteArray(8).also(random::nextBytes).toHex()

private fun md5(text: String): String = MessageDigest.getInstance("MD5").digest(text.toByteArray()).toHex()

private fun ByteArray.toHex(): String = joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
