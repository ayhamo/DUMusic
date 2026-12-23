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
