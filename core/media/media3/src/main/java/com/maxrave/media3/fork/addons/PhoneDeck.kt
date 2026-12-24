/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.media3.fork.addons

import androidx.media3.exoplayer.ExoPlayer
import com.maxrave.domain.data.player.GenericMediaItem

/** What `CrossfadeExoPlayerAdapter` lets the addons' part see and do. Main thread only. */
internal interface PhoneDeck {
    /** The player being heard, when nothing else is changing players; null during a load, a transition, a mix or a cast. */
    val steady: ExoPlayer?
    val item: GenericMediaItem?
    val nextItem: GenericMediaItem?

    /** The user pressed play, whether or not the sound has come yet. */
    val wantsToPlay: Boolean
    val volume: Float

    /** Whether [player] is the current one and no crossfade sets its level, also while it is paused. */
    fun isAlone(player: ExoPlayer): Boolean

    /** Whether the item plays as a video, live or on another device. */
    fun isOffLimits(item: GenericMediaItem): Boolean

    /** Milliseconds of the playing song until the next one begins to be heard. */
    fun msUntilNext(): Long

    /** How long [videoId] is, when a player for it has been prepared. */
    fun knownDurationMs(videoId: String): Long?

    /** Another player of the kind the app plays with, holding nothing. */
    fun build(videoId: String): Spare

    /** Makes [spare] the player being heard. Both play the same moment, so nobody is told of another song. */
    fun take(spare: Spare)

    /** Loads the playing song again where it is. */
    fun reload()

    /** Prepares the next song again, unless it is already being heard. */
    fun prepareAgain(videoId: String)

    class Spare(
        val player: ExoPlayer,
        /** The adapter's own part of it. */
        val own: Any,
    )
}
