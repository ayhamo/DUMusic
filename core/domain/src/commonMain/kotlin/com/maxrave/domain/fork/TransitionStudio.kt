/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import kotlin.concurrent.Volatile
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

    /**
     * The transition as it would play with the first song, [lengthSec] long, at [positionSec]; the one that plays while it
     * does. Null while one of the songs isn't analysed, unless the user's own mix plays all the same. Throws when it can't
     * be planned.
     */
    suspend fun look(pair: SongPair, positionSec: Double, lengthSec: Double = 0.0): TransitionPicture?

    /** What is changed is the mix that [look] shows at [positionSec]. */
    suspend fun change(pair: SongPair, change: TransitionChange, positionSec: Double = 0.0)

    /**
     * Plays the transition by itself, saying where it is in seconds from the mix's start, and returns at its end.
     * Cancel to stop. False when it can't be played.
     */
    suspend fun preview(pair: SongPair, at: (Double) -> Unit): Boolean

    /**
     * Makes the coming mix ready and says from which second of the first song to play for it to be heard soon; null when
     * there is none ahead.
     */
    suspend fun hearFrom(pair: SongPair, positionSec: Double): Double? = null

    /** Null when it was done, or there was nothing to do. */
    suspend fun draw(pair: SongPair, change: DrawingChange, positionSec: Double = 0.0): DrawingRefusal? = null

    /** Null while the song isn't analysed. */
    suspend fun facts(id: String): SongFacts? = null

    /** Null once the song is analysed, and for one that isn't to be. */
    suspend fun progress(id: String): AnalysisProgress? = null

    /** Analyses all coming songs of the queue, or only the next few again. */
    fun analyseQueue(on: Boolean) = Unit

    suspend fun queueAnalysis(): QueueAnalysis? = null

    /**
     * Lets one song be [bySec] further on at the mix's start, by [step]: whole beats are counted from where the song is, so
     * an earlier nudge stays. Null when it got there.
     */
    suspend fun place(pair: SongPair, positionSec: Double, outgoing: Boolean, bySec: Double, step: MoveStep): MoveHeld? = null

    /** Whether the user changed how [pair] mixes; also known when there is nothing to look at. */
    fun isEdited(pair: SongPair): Boolean = false

    fun canUndo(pair: SongPair): Boolean = false

    /** Why changes aren't kept; null when they are. */
    fun unsaved(): MixesUnsaved? = null

    /** The mix that is being heard; null while there is none, or when the player can't tell. */
    fun heard(): SongPair? = null

    /** How many seconds of [pair]'s mix were heard, from its window's start; null while it isn't heard. */
    fun heardSec(pair: SongPair): Double? = null

    /** An overview was opened, or the last one closed: what only it needs may go. */
    fun shown(on: Boolean) = Unit

    companion object {
        /** Whether an overview is open: only then are the songs' bands read and made for songs that lack them. */
        @Volatile
        var detailed = false
            private set

        fun show(on: Boolean) {
            detailed = on
            instance?.shown(on)
        }

        /** The overview is open but nobody sees it: as closed for what only it needs, and nothing is let go of. [show] ends it. */
        fun rest() {
            detailed = false
        }

        private val current = MutableStateFlow<TransitionStudio?>(null)

        var instance: TransitionStudio?
            get() = current.value
            set(value) {
                current.value = value
            }

        /** [TransitionStudio.changes] of the one there is; the player sets it only while Automix is on. */
        @OptIn(ExperimentalCoroutinesApi::class)
        val changes: Flow<Any?> = current.flatMapLatest { it?.changes?.map { count -> it to count } ?: flowOf(null) }
    }
}

/** UNREADABLE: the saved mixes can't be read, and nothing is changed. NOT_WRITTEN: a change plays, but only until the app closes. */
enum class MixesUnsaved { UNREADABLE, NOT_WRITTEN }

data class SongPair(val from: String, val to: String)

/** What the user may set. The names are the mix file's own. */
sealed interface TransitionChange {
    data class Preset(val name: String) : TransitionChange

    /** 0: as long as fits best. */
    data class Bars(val bars: Int) : TransitionChange

    data class BeatMatch(val name: String) : TransitionChange

    /** One curve of the transition: [lane] is one of [TransitionPicture.Choice.lane]. */
    data class Shape(val lane: String, val name: String) : TransitionChange

    /** The next song comes in [sec] after the mix's start; 0: with it. */
    data class Late(val sec: Double) : TransitionChange

    /** Lets Automix choose again where the two songs meet. */
    data object Unplace : TransitionChange

    /** Marks a transition as one to keep. */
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
    /** The user's settings; "auto" and 0 where nothing is set. */
    val preset: String,
    val length: Int,
    val beatMatch: String,
    val locked: Boolean,
    val shapes: List<Choice>,
    val overview: TransitionOverview,
) {
    /** A curve and the shapes it can have. */
    class Choice(val lane: String, val now: String, val names: List<String>)

    companion object {
        val PRESETS = listOf("auto", "custom", "smooth", "rise", "wave", "blend", "slam", "melt", "afterglow", "surge", "dissolve", "none", "loop")
        val LENGTHS = listOf(0, 2, 4, 8, 16, 32)
        val BEAT_MATCHES = listOf("auto", "sync", "glide", "off")
    }
}
