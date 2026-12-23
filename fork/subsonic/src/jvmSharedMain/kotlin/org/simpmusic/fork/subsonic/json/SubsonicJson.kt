/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.json

import kotlinx.serialization.json.Json

/** Forgiving on purpose: servers add fields, send ids as numbers and null where a value is expected. */
internal val SubsonicJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}
