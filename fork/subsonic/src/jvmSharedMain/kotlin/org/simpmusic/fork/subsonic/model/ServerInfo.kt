/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.Serializable

/** What `ping` tells about a server. */
data class ServerInfo(
    /** The Subsonic version it speaks, e.g. 1.16.1. */
    val protocolVersion: String?,
    /** `navidrome`, and its own version, from OpenSubsonic servers. */
    val name: String?,
    val version: String?,
    val isOpenSubsonic: Boolean,
)

/** A checked login: the account's name (also for an API key), the server and what it can do. */
data class LoginResult(val username: String?, val server: ServerInfo, val extensions: Extensions)

/** One OpenSubsonic extension and the versions of it the server has. */
@Serializable
data class Extension(val name: String, val versions: List<Int> = emptyList())

class Extensions(val all: List<Extension>) {
    fun has(name: String, version: Int = 1): Boolean = all.any { it.name == name && version in it.versions }

    companion object {
        const val API_KEY = "apiKeyAuthentication"

        /** Version 2 adds word timing. */
        const val SONG_LYRICS = "songLyrics"
    }
}
