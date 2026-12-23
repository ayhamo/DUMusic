/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.auth.Credentials
import org.simpmusic.fork.subsonic.error.SubsonicException
import org.simpmusic.fork.subsonic.http.Transport
import org.simpmusic.fork.subsonic.model.Extensions
import org.simpmusic.fork.subsonic.model.LoginResult
import org.simpmusic.fork.subsonic.model.ServerInfo

/** The server itself: is it there, does the login work, what can it do. */
class SystemApi internal constructor(private val transport: Transport, private val credentials: Credentials) {
    suspend fun ping(): ServerInfo =
        transport.call("ping") { ServerInfo(it.version, it.type, it.serverVersion, it.openSubsonic) }

    suspend fun extensions(): Extensions =
        transport.call("getOpenSubsonicExtensions") { Extensions(it.openSubsonicExtensions) }

    /** The account an API key belongs to. */
    suspend fun apiKeyUsername(): String? = transport.call("tokenInfo") { it.tokenInfo?.username }

    /** Tries the login out. Whatever is wrong with the address or the login comes as its own [SubsonicException]. */
    suspend fun checkLogin(): LoginResult = when (credentials) {
        is Credentials.Password -> checkPassword(credentials.username)
        is Credentials.ApiKey -> checkApiKey()
    }

    private suspend fun checkPassword(username: String): LoginResult {
        val server = ping()
        val extensions = try {
            if (server.isOpenSubsonic) extensions() else Extensions(emptyList())
        } catch (_: SubsonicException.NotSupported) {
            Extensions(emptyList())
        }
        return LoginResult(username, server, extensions)
    }

    /** Extensions first, which need no login: an older server answers a key with a confusing "missing parameter". */
    private suspend fun checkApiKey(): LoginResult {
        val extensions = try {
            extensions()
        } catch (_: SubsonicException.WrongPath) {
            null // the call is missing, or the address is wrong: the ping tells which
        } catch (_: SubsonicException.Refused) {
            null
        }
        if (extensions != null && !extensions.has(Extensions.API_KEY)) throw SubsonicException.ApiKeyNotSupported()
        val server = try {
            ping()
        } catch (_: SubsonicException.Refused) {
            throw SubsonicException.ApiKeyNotSupported()
        }
        return LoginResult(apiKeyUsername(), server, extensions ?: throw SubsonicException.ApiKeyNotSupported())
    }
}
