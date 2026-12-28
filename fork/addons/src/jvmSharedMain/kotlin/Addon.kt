/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons

import org.simpmusic.fork.addons.limits.LimitChoice
import org.simpmusic.fork.addons.net.Links
import org.simpmusic.fork.addons.net.UserAgents
import org.simpmusic.fork.addons.protocol.AddonAddress

/**
 * One addon as the user set it up. [address] usually holds the user's key, so it is a secret:
 * [toString] shows only the host, and nothing in this module logs or returns the rest.
 */
class Addon(
    /** The app's own id for this entry. Limits and health are kept by it, so no key is ever stored with them. */
    val id: String,
    address: String,
    /** The `quality` option the user picked, or null for the addon's first. */
    val quality: String? = null,
    val userAgent: String = UserAgents.FIREFOX,
    val limits: LimitChoice = LimitChoice.AUTOMATIC,
    /** It gave a manifest before, so one that is missing now is an error. */
    val hasManifest: Boolean = false,
) {
    val base: String = AddonAddress.baseOf(address)
    val host: String get() = Links.shownHost(base)

    override fun toString() = "Addon($id, $host)"
}
