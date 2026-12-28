/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.http

import com.maxrave.domain.fork.addons.ComingCopy
import com.maxrave.domain.fork.addons.QualityBadge
import kotlinx.serialization.Serializable

/** What an add-on has to say about the song playing. Null in [PlayerDto] while no add-on is on. */
@Serializable
internal data class PlayingQualityDto(
    val videoId: String,
    val badge: QualityBadge?,
    val looking: Boolean,
    /** An add-on's copy plays, not YouTube's. */
    val fromAddon: Boolean,
    val details: String?,
    /** The add-ons can be asked for this song at all. */
    val changeable: Boolean,
    /** A copy that is on its way, or waits for its turn. */
    val coming: ComingCopyDto?,
)

@Serializable
internal data class ComingCopyDto(val step: ComingCopy.Step, val lossless: Boolean)
