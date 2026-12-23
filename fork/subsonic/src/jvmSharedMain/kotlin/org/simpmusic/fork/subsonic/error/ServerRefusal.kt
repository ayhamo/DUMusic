/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.error

import org.simpmusic.fork.subsonic.model.ServerError

/** Subsonic's error codes as types; see https://opensubsonic.netlify.app/docs/responses/error/. */
internal fun ServerError.toException(serverVersion: String?): SubsonicException {
    val text = message?.takeIf { it.isNotBlank() }
    return when (code) {
        20 -> SubsonicException.AppTooOld()
        30 -> SubsonicException.ServerTooOld(serverVersion)
        40 -> SubsonicException.WrongLogin(text ?: "Wrong username or password")
        41, 42 -> SubsonicException.PasswordNotSupported()
        44 -> SubsonicException.WrongLogin(text ?: "Invalid API key")
        50 -> SubsonicException.NotAllowed(text ?: "Your account isn't allowed to do that")
        70 -> SubsonicException.NotFound(text ?: "The server doesn't have that")
        else -> SubsonicException.Refused(code, text ?: "Server refused the request")
    }
}
