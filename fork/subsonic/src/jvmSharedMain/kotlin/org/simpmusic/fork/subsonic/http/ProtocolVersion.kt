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
package org.simpmusic.fork.subsonic.http

/** A Subsonic REST version such as 1.16.1. */
internal data class ProtocolVersion(val major: Int, val minor: Int, val patch: Int) : Comparable<ProtocolVersion> {
    override fun compareTo(other: ProtocolVersion): Int =
        compareValuesBy(this, other, ProtocolVersion::major, ProtocolVersion::minor, ProtocolVersion::patch)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        /** The first with token login; every other call this module makes is older. */
        val OLDEST = ProtocolVersion(1, 13, 0)
        val NEWEST = ProtocolVersion(1, 16, 1)

        fun parse(text: String?): ProtocolVersion? {
            val parts = text?.split('.')?.map { it.toIntOrNull() ?: return null } ?: return null
            if (parts.size !in 2..3) return null
            return ProtocolVersion(parts[0], parts[1], parts.getOrElse(2) { 0 })
        }
    }
}

/**
 * The version to name in requests. A server refuses a client newer than itself, so this starts at the
 * oldest one and follows what the server says in its answers.
 */
internal class NegotiatedVersion {
    @Volatile
    var current: ProtocolVersion = ProtocolVersion.OLDEST
        private set

    /** Whether the server has answered properly once, so that its address is known to be right. */
    @Volatile
    var isKnown: Boolean = false
        private set

    fun learn(server: ProtocolVersion) {
        current = server.coerceIn(ProtocolVersion.OLDEST, ProtocolVersion.NEWEST)
        isKnown = true
    }
}
