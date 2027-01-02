/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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

    /** A list ended before its own total, also when it was asked again. */
    class CutShort(rows: Int, total: Int) : SpotifyException("Spotify gave only $rows of $total rows")

    /** An answer in a shape this version doesn't know. */
    class UnknownAnswer(reason: String) : SpotifyException("Spotify answered something unexpected ($reason)")
}
