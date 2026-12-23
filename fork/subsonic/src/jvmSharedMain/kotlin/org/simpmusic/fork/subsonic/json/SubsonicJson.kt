package org.simpmusic.fork.subsonic.json

import kotlinx.serialization.json.Json

/** Forgiving on purpose: servers add fields, send ids as numbers and null where a value is expected. */
internal val SubsonicJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}
