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
    is SpotifyException, is ResponseException -> SpotifyTrouble(Kind.Other)
    is IOException -> SpotifyTrouble(Kind.Offline)
    else -> SpotifyTrouble(Kind.Other)
}
