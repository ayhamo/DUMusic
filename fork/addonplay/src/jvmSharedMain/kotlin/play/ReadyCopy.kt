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
package org.simpmusic.fork.addonplay.play

import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Song

/**
 * An addon's copy that was compared with YouTube's sound and is the same recording. A player shows YouTube's
 * times and plays the copy [offsetSec] later in its own file.
 */
class ReadyCopy(
    val song: Song,
    copy: AddonCopy,
    /** `copyTime = youtubeTime + offsetSec`. */
    val offsetSec: Double,
    /** What makes it as loud as YouTube's. */
    val gainDb: Double,
    /** What the decoder found, over what the addon said. */
    val format: AudioFormat,
    private val madeAt: Long,
) {
    /** The same file with a newer link, once the old one has run out. */
    @Volatile
    var copy: AddonCopy = copy
        internal set

    /** Whether its link can still be opened without asking the addon again. */
    internal fun fresh(now: Long) = now - madeAt < LINK_MS

    val gain: Float get() = Math.pow(10.0, gainDb / 20).toFloat()

    override fun toString() = "ReadyCopy($copy, %.1f ms, %.1f dB)".format(java.util.Locale.ROOT, offsetSec * 1000, gainDb)

    private companion object {
        /** Signed links live about 5 minutes. */
        const val LINK_MS = 4 * 60_000L
    }
}
