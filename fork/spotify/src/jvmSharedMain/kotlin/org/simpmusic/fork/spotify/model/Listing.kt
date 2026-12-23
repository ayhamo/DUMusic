/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.model

/**
 * What a service said a list holds.
 *
 * [complete] is true only when every page was read and the service had no more. A failed page, a page limit, or a list
 * as long as the service shows at most (YouTube Music stops liked songs at 5,000) make it false. The sync changes
 * nothing on an incomplete listing.
 *
 * [counted] is false when every page came, but a row couldn't be read or the service's own count isn't the number of
 * rows. A song missing from such a list may still be in it, so its absence proves nothing.
 */
data class Listing<out T>(val items: List<T>, val complete: Boolean, val counted: Boolean = true)
