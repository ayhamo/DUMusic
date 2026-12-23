/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.auth

/** How to sign in. Neither kind shows its secret in [toString]. */
sealed class Credentials {
    class Password(val username: String, internal val password: String) : Credentials() {
        override fun toString() = "Password(username=$username)"
    }

    /** OpenSubsonic `apiKeyAuthentication`; Navidrome has it since 0.65. */
    class ApiKey(internal val key: String) : Credentials() {
        override fun toString() = "ApiKey"
    }
}
