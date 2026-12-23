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
import org.simpmusic.fork.addons.Song

/** What the phone's and the PC's player do for [AddonFollower]. Each function moves to the player's own thread itself. */
interface AddonPlayer {
    /** The song being heard, or null when there is none. */
    suspend fun now(): Now?

    /** The song after it, or null at the end of the queue. */
    suspend fun next(): Track?

    /** Moves the playing song to [to], or back to YouTube for null, without a gap where that is possible. */
    suspend fun swap(videoId: String, to: ReadyCopy?): Swap

    /** A copy for the next song is ready: what was prepared of it from YouTube is thrown away, unless it is already heard. */
    suspend fun reloadNext(videoId: String)

    /** Loads the playing song again from the same second, from whatever `readyFor` says now. */
    suspend fun reload()
}

/**
 * @param usable false for what addons don't touch: videos, live streams, downloads, the user's own files, and
 *   everything while another device plays.
 * @param youtubeKbps what YouTube's audio of it has, when known.
 */
class Track(val song: Song, val usable: Boolean, val youtubeKbps: Int? = null)

/**
 * @param playing the user pressed play, whether or not a sound comes.
 * @param stalled it waits for data.
 * @param nextInSec how long until the next song begins to be heard.
 */
class Now(
    val track: Track,
    val source: ReadyCopy?,
    val playing: Boolean,
    val stalled: Boolean,
    val positionSec: Double,
    val durationSec: Double,
    val nextInSec: Double,
)

enum class Swap {
    DONE,

    /** Not at this moment (a transition runs, or the song is almost over): ask again. */
    LATER,

    /** This copy can't take over. */
    FAILED,
}

/** Decodes a part of a song as fast as it can, without a sound. Null: it couldn't be read. */
interface SoundReader {
    suspend fun youtube(videoId: String, fromSec: Double, seconds: Double): Sound?

    suspend fun copy(copy: AddonCopy, fromSec: Double, seconds: Double): Sound?
}

/** @param mono at `WindowFit.RATE`. The rest is what the decoder said, null where it didn't. */
class Sound(
    val mono: FloatArray,
    val codec: String? = null,
    val durationSec: Double? = null,
    val sampleRate: Int? = null,
    val bitDepth: Int? = null,
    val channels: Int? = null,
)
