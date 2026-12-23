/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.Serializable
import org.simpmusic.fork.subsonic.json.BlankAsNull

@Serializable
data class RadioStation(
    val id: String,
    val name: String,
    val streamUrl: String,
    @Serializable(BlankAsNull::class) val homePageUrl: String? = null,
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
)
