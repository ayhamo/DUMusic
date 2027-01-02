/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
    /** With [atmos]: a mix was already found and waits for a stereo copy, so only stereo rows are opened. */
    val atmosWaits: Boolean = false,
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
    /** An addon couldn't be reached or had trouble of its own: worth another try in a minute too. */
    val down: Boolean,
)
