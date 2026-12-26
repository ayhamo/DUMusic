/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** How one song goes into the next: to look at, to change and to listen to. Set by the player; iOS has none. */
interface TransitionStudio {
    /** Goes up when a song is analysed or a transition is saved: what [look] gave is old then. */
    val changes: StateFlow<Int>

    /** The transition as it would play with the first song at [positionSec]; null while one of the songs isn't analysed. */
    suspend fun look(pair: SongPair, positionSec: Double): TransitionPicture?

    suspend fun change(pair: SongPair, change: TransitionChange)

    /**
     * Lets one song be [bySec] further on at the mix's start, on a bar line, or by exactly that much with [exact].
     * False: it can't go further.
     */
    suspend fun move(pair: SongPair, positionSec: Double, outgoing: Boolean, bySec: Double, exact: Boolean): Boolean

    /**
     * Plays the transition by itself, saying where it is in seconds from the mix's start, and returns at its end.
     * Cancel to stop. False when it can't be played.
     */
    suspend fun preview(pair: SongPair, at: (Double) -> Unit): Boolean

    companion object {
        private val current = MutableStateFlow<TransitionStudio?>(null)

        var instance: TransitionStudio?
            get() = current.value
            set(value) {
                current.value = value
            }

        /** [TransitionStudio.changes] of the one there is; the player sets it only while Mix on the beat is on. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val changes: Flow<Any?> = current.flatMapLatest { it?.changes?.map { count -> it to count } ?: flowOf(null) }
    }
}

data class SongPair(val from: String, val to: String)

/** What the user may set. The names are the mix file's own. */
sealed interface TransitionChange {
    data class Preset(val name: String) : TransitionChange

    /** 0: as long as fits best. */
    data class Bars(val bars: Int) : TransitionChange

    data class BeatMatch(val name: String) : TransitionChange

    /** One curve of the transition: [lane] is one of [TransitionPicture.Choice.lane]. */
    data class Shape(val lane: String, val name: String) : TransitionChange

    /** A locked transition can't be changed here. */
    data class Lock(val on: Boolean) : TransitionChange

    data object Reset : TransitionChange
}

class TransitionPicture(
    /** blend, glide, loop, filter, fade, handover, bridge, dropin, muffle or echo. */
    val kind: String,
    /** 0 where the mix doesn't count bars. */
    val bars: Int,
    val fromBpm: Double,
    val toBpm: Double,
    val seconds: Double,
    /** The song seconds at the mix's start. */
    val fromSec: Double,
    val toSec: Double,
    /** What the pictures cover, in seconds from the mix's start. */
    val start: Double,
    val end: Double,
    val from: Deck,
    val to: Deck,
    /** Bar lines, in seconds from the mix's start. */
    val barLines: List<Double>,
    /** Why it is like this and what couldn't be done, in English. */
    val notes: List<String>,
    /** The user's settings; "auto" and 0 where nothing is set. */
    val preset: String,
    val length: Int,
    val beatMatch: String,
    val edited: Boolean,
    val locked: Boolean,
    val shapes: List<Choice>,
) {
    /** One song over the picture, all from 0 to 1 and evenly spaced: the sound itself, its fader and its bass. */
    class Deck(val sound: FloatArray, val volume: FloatArray, val bass: FloatArray)

    /** A curve and the shapes it can have. */
    class Choice(val lane: String, val now: String, val names: List<String>)

    companion object {
        val PRESETS = listOf("auto", "smooth", "rise", "blend", "wave", "melt", "slam", "afterglow", "surge", "dissolve", "none", "loop", "custom")
        val LENGTHS = listOf(0, 2, 4, 8, 16, 32)
        val BEAT_MATCHES = listOf("auto", "sync", "glide", "off")
    }
}
