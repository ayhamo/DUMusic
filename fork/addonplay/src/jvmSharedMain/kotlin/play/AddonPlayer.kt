/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay.play

import com.maxrave.domain.fork.KnownIsrcs
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.Song
import java.io.IOException
import java.net.SocketException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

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
 * @param youtubeKbps asks what YouTube's audio of it has, null when not known. Only asked when a search starts.
 */
/** With the recording's ISRC, if the app has come across it: rows with the same one go first. */
internal fun Song.withIsrc(): Song = if (isrc != null) this else copy(isrc = KnownIsrcs.of(id))

class Track(val song: Song, val usable: Boolean, val youtubeKbps: suspend () -> Int? = { null })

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

    /** @throws NotReached when the connection failed, which says nothing about the file. */
    suspend fun copy(copy: AddonCopy, fromSec: Double, seconds: Double): Sound?
}

/** There was no connection to a copy's server. */
class NotReached : IOException("no connection") {
    companion object {
        /** Whether [e] came from the connection, and not from what the server said or the file holds. A server that is only slow doesn't count. */
        fun isBehind(e: Throwable): Boolean =
            generateSequence(e) { it.cause }.take(10).any { it is SocketException || it is UnknownHostException || it is SSLException }
    }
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
