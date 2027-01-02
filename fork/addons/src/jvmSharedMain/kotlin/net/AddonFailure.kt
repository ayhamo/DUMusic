/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.net

/** Why an addon gave no answer. The message never holds more of a link than its host. */
class AddonFailure private constructor(
    val kind: Kind,
    message: String,
    val status: Int? = null,
    internal val retryAfterSec: Double? = null,
    /** No connection came about, or it broke: this may be the device's network, and says nothing of the addon. */
    internal val unreached: Boolean = false,
    /** It was waited for long enough: asking again at once would only double the wait. */
    internal val slow: Boolean = false,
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

        fun unreached(message: String, slow: Boolean = false) = AddonFailure(Kind.DOWN, message, unreached = true, slow = slow)

        fun error(message: String, status: Int? = null) = AddonFailure(Kind.ERROR, message, status)

        fun redirected(why: String) = AddonFailure(Kind.ERROR, "redirected: $why", REFUSED_HOP)
    }
}
