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
package org.simpmusic.fork.addons.net

/** Why an addon gave no answer. The message never holds more of a link than its host. */
class AddonFailure private constructor(
    val kind: Kind,
    message: String,
    val status: Int? = null,
    internal val retryAfterSec: Double? = null,
) : Exception(Links.scrub(message)) {
    enum class Kind {
        /** It doesn't have the song: ask the next row or addon. Not a fault. */
        MISS,

        /** Its request limit is reached. Not a fault. */
        LIMIT,

        /** Not reachable, or broken for now. */
        DOWN,

        /** It refused, or answered with something that can't be used. */
        ERROR,
    }

    internal companion object {
        const val OWN_APP = "only works in its own app"

        /** Marks a redirect that was refused, as opposed to a request that merely failed. */
        const val REFUSED_HOP = -1

        fun miss(message: String, status: Int? = null) = AddonFailure(Kind.MISS, message, status)

        fun limit(message: String) = AddonFailure(Kind.LIMIT, message)

        fun down(message: String, status: Int? = null, retryAfterSec: Double? = null) =
            AddonFailure(Kind.DOWN, message, status, retryAfterSec)

        fun error(message: String, status: Int? = null) = AddonFailure(Kind.ERROR, message, status)

        fun redirected(why: String) = AddonFailure(Kind.ERROR, "redirected: $why", REFUSED_HOP)
    }
}
