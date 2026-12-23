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
