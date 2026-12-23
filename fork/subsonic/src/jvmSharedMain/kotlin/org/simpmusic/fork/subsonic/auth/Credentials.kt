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
