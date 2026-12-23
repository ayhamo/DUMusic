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
