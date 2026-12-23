/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
