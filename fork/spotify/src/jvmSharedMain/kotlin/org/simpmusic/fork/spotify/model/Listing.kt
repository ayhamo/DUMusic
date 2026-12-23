package org.simpmusic.fork.spotify.model

/**
 * What a service said a list holds.
 *
 * [complete] is true only when every page was read and the service had no more. A failed page, a page limit, or a list
 * as long as the service shows at most (YouTube Music stops liked songs at 5,000) make it false. The sync changes
 * nothing on an incomplete listing.
 */
data class Listing<out T>(val items: List<T>, val complete: Boolean)
