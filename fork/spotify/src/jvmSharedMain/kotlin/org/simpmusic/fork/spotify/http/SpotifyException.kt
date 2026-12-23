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
package org.simpmusic.fork.spotify.http

import java.io.IOException

/** What can go wrong with Spotify, one type per thing the user or the caller can do about it. */
sealed class SpotifyException(message: String) : IOException(message) {
    /** Nobody is signed in to Spotify, or the web sign-in ran out. */
    class NotSignedIn : SpotifyException("Not signed in to Spotify")

    /** The user took the developer app's access back, or deleted the app: connect again. */
    class AccessTaken(reason: String) : SpotifyException("Spotify no longer accepts this connection ($reason)")

    /** Asked too often. Nothing is sent before [untilMs]. */
    class RateLimited(val untilMs: Long, val dailyQuota: Boolean) :
        SpotifyException(if (dailyQuota) "Spotify's daily limit is used up" else "Spotify asked for a break")

    /** 403: not the user's playlist, an account the developer app doesn't list, or no Premium. */
    class Refused(reason: String) : SpotifyException("Spotify refused: $reason")

    class NotFound : SpotifyException("Spotify doesn't have this")

    /** The network or Spotify's server failed. A change that was sent may or may not have been made. */
    class Unavailable(reason: String) : SpotifyException("Spotify isn't answering ($reason)")

    /** An answer in a shape this version doesn't know. */
    class UnknownAnswer(reason: String) : SpotifyException("Spotify answered something unexpected ($reason)")
}
