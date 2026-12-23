/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.addons

import com.maxrave.domain.data.player.GenericMediaItem
import com.simpmusic.media_jvm.mpv.MpvPlayer

/** What `MpvPlayerAdapter` lets the addons' part see and do. Only on the player's thread. */
internal interface PcDeck {
    /** The player being heard, when nothing else is changing players; null during a load, a crossfade, a video or a cast. */
    val steady: MpvPlayer?
    val item: GenericMediaItem?
    val nextItem: GenericMediaItem?
    val wantsToPlay: Boolean
    val speed: Float

    /** Whether [player] is the current one and no crossfade sets its level, also while it is paused. */
    fun isAlone(player: MpvPlayer): Boolean

    /** Whether the item plays as a video, live or on another device. */
    fun isOffLimits(item: GenericMediaItem): Boolean

    /** Milliseconds of the playing song until the next one begins to be heard. */
    fun msUntilNext(): Long

    /** How long [videoId] is, when a player for it has been prepared. */
    fun knownDurationMs(videoId: String): Long?

    /** Another player at the levels and effects of the others, holding nothing. */
    fun build(videoId: String): MpvPlayer?

    /** What a player opens for YouTube's audio of [item]. */
    suspend fun youtubeUrl(item: GenericMediaItem): String?

    /** Makes [spare] the player being heard. Both play the same moment, so nobody is told of another song. */
    fun take(spare: MpvPlayer)

    /** Loads the playing song again where it is. */
    fun reload()

    /** Prepares the next song again, unless it is already being heard. */
    fun prepareAgain(videoId: String)
}
