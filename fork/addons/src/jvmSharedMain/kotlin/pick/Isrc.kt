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
package org.simpmusic.fork.addons.pick

/** A recording's international code: equal codes are the same recording, whatever the titles say. */
internal object Isrc {
    private val SHAPE = Regex("[A-Z]{2}[A-Z0-9]{3}[0-9]{7}")

    /** The code in [text] without its separators, or null when there is none. */
    fun of(text: String?): String? =
        text?.uppercase()?.filter { it in 'A'..'Z' || it in '0'..'9' }?.takeIf(SHAPE::matches)
}
