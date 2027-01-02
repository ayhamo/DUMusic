/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.lists

import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.CancellationException
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotifyapp.SpotifyTrouble
import org.simpmusic.fork.spotifyapp.SpotifyTrouble.Kind
import java.io.IOException

internal suspend fun <T> orTrouble(ask: suspend () -> T): T = try {
    ask()
} catch (e: Exception) {
    throw trouble(e)
}

/** [error] as the screens tell it apart. A cancelled job stays one. */
internal fun trouble(error: Throwable): Throwable = when (error) {
    is CancellationException, is SpotifyTrouble -> error
    is SpotifyException.NotSignedIn, is SpotifyException.AccessTaken -> SpotifyTrouble(Kind.SignedOut)
    is SpotifyException.RateLimited -> SpotifyTrouble(Kind.TooManyRequests)
    is SpotifyException.Unavailable -> SpotifyTrouble(Kind.Offline)
    is SpotifyException.CutShort -> SpotifyTrouble(Kind.CutShort)
    is SpotifyException, is ResponseException -> SpotifyTrouble(Kind.Other)
    is IOException -> SpotifyTrouble(Kind.Offline)
    else -> SpotifyTrouble(Kind.Other)
}
