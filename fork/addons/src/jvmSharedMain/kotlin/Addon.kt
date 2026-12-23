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
) {
    val base: String = AddonAddress.baseOf(address)
    val host: String get() = Links.shownHost(base)

    override fun toString() = "Addon($id, $host)"
}
