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
package org.simpmusic.fork.addons.resolve

import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.Tier
import org.simpmusic.fork.addons.pick.Quality

/** How a song's copy is wanted. */
data class AddonOptions(
    val tier: Tier = Tier.LOSSLESS,
    /** How far a copy's length may be from the song's, 0 to 10 s. Downloads always use 2 s. */
    val slackSec: Double = 5.0,
    /** Take a Dolby Atmos mix first. Without a decoder for it nothing changes. */
    val atmos: Boolean = false,
    val forDownload: Boolean = false,
    /** The bitrate YouTube plays now: a lossy copy must be well over it. */
    val youtubeKbps: Int? = null,
    /** Take nothing under this [Quality] rank: for the pass after a copy that plays. */
    val minRank: Int = Quality.LOSSY,
)

/** What one addon did for a song, in words fit for a log. */
data class AddonReport(
    val addonId: String,
    val addonName: String,
    /** Rows of its search that are the song. */
    val matches: Int,
    /** Why rows, or the whole addon, were passed over. */
    val notes: List<String>,
)

/** @param copy null: the song stays YouTube's. */
class AddonOutcome(
    val copy: AddonCopy?,
    val reports: List<AddonReport>,
    /** A request limit was in the way: worth another try in a minute. */
    val limited: Boolean,
)
