/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.mediaservice.handler.PlayerEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.Duration.Companion.seconds

/** The transitions between the playing song and the ones after it. Used from the player's thread. */
class QueueTransitions(private val player: MediaPlayerHandler) {
    private val studio get() = TransitionStudio.instance
    private var preview: Job? = null

    /** Goes up when the playing song has gone somewhere from where its mix may be planned otherwise. */
    private val moved = MutableStateFlow(0)

    /** Says when what [overview] gave is old. */
    val changes: Flow<Any?> =
        combine(player.queueData, player.nowPlaying, TransitionStudio.changes, moved) { queue, song, studio, moved -> listOf(queue, song, studio, moved) }

    /**
     * Two songs of the queue. [ahead]: how far the first is after the playing one; -1 for the mix that is [heard]. [steps]:
     * how many pairs lie before this one.
     */
    class Place(val from: Track, val to: Track?, val ahead: Int, val heard: Boolean, val last: Boolean, val steps: Int) {
        val pair get() = to?.let { SongPair(from.videoId, it.videoId) }
    }

    private val mixed = MutableStateFlow<SongPair?>(null)

    /** The songs of the mix that is being heard; only while [follow] runs. */
    val heard: StateFlow<SongPair?> = mixed.asStateFlow()

    /**
     * Keeps [heard], and tells [changes] of the playing song's way. A mix is said to run before the next song becomes the
     * playing one, so the song it leaves is remembered. [heard] ends with the mix's window, before the player is done.
     */
    suspend fun follow() {
        coroutineScope {
            launch {
                while (true) {
                    delay(LOOK_AGAIN_MS)
                    if (looked?.isOld() == true) {
                        looked = null
                        moved.value++
                    }
                }
            }
            var before: String? = null
            var from: String? = null
            combine(player.controlState, player.nowPlaying, MixWindow.isOver) { control, song, over -> Triple(control.isCrossfading, song?.mediaId, over) }.collect { (mixing, id, over) ->
                if (!mixing) {
                    from = null
                } else if (from == null || (before != from && id != before)) {
                    // the overview may open in the middle of a mix: then the player still knows
                    from = before ?: studio?.heard()?.takeIf { it.to == id }?.from
                }
                before = id
                mixed.value = from?.takeIf { !over && id != null && it != id }?.let { SongPair(it, id!!) }
            }
        }
    }

    /** The playing song's mix as it was last looked at, with the song at [at]. */
    private inner class Looked(val song: String, val at: Double, val heardFrom: Double) {
        private fun isPast(sec: Double) = sec > heardFrom - TOO_LATE_SEC

        /** Past the mix it was planned with, or back where there may be an earlier one. */
        fun isOld(): Boolean {
            if (heard.value != null || player.nowPlaying.value?.mediaId != song) return false
            val now = position(0)
            return isPast(now) != isPast(at) || now < at - BACK_SEC
        }
    }

    private var looked: Looked? = null

    /** The queue as it is now. In a shuffled one the player searches all songs for its place, so it is asked only once. */
    private inner class Line {
        private val songs = player.queueData.value?.data?.listTracks.orEmpty()
        private val now = player.currentOrderIndex()
        private val left =
            heard.value?.takeIf { songs.getOrNull(now)?.videoId == it.to }?.let { pair ->
                songs.getOrNull(now - 1)?.takeIf { it.videoId == pair.from } ?: songs.firstOrNull { it.videoId == pair.from }
            }

        fun place(steps: Int): Place? {
            if (left != null && steps == 0) return Place(left, songs[now], -1, heard = true, last = now + 1 >= songs.size, steps = 0)
            val ahead = if (left == null) steps else steps - 1
            val from = songs.getOrNull(now + ahead) ?: return null
            return Place(from, songs.getOrNull(now + ahead + 1), ahead, heard = false, last = now + ahead + 2 >= songs.size, steps = steps)
        }
    }

    /** The pair [steps] after the first one shown: that of the mix that is heard, or else the playing song's. */
    fun place(steps: Int): Place? = Line().place(steps)

    /**
     * The pair [by] after [of], which was [steps] after the first when it was last seen: the queue may have moved on since.
     * The first pair when [of] is gone.
     */
    fun place(of: SongPair?, steps: Int, by: Int): Place? {
        val line = Line()
        if (of == null) return line.place((steps + by).coerceAtLeast(0)) ?: line.place(0)
        val found = generateSequence(0) { it + 1 }.map { line.place(it) }.takeWhile { it != null }.filterNotNull().filter { it.pair == of }.minByOrNull { abs(it.steps - steps) }
        if (found == null) return line.place(0)
        return if (by == 0) found else line.place((found.steps + by).coerceAtLeast(0)) ?: found
    }

    /** What there is to show of the pair [by] after [of]; see [place]. Null while nothing plays. */
    suspend fun overview(of: SongPair?, steps: Int, by: Int): MixOverview? {
        val place = place(of, steps, by) ?: return null
        val to = place.to
        val pair = place.pair
        var fault: String? = null
        val at = position(place.ahead)
        val picture =
            try {
                pair?.let { studio?.look(it, at, place.from.durationSeconds?.toDouble() ?: 0.0) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fault = e.message ?: e.toString()
                null
            }
        if (place.ahead == 0) looked = picture?.let { Looked(place.from.videoId, at, it.overview.heardFrom) }
        val ofFrom = if (to == null) null else studio?.progress(place.from.videoId)
        return MixOverview(
            from = MixOverview.Song(place.from, studio?.facts(place.from.videoId)),
            to = to?.let { MixOverview.Song(it, studio?.facts(it.videoId)) },
            picture = picture,
            fault = fault,
            heard = place.heard,
            steps = place.steps,
            last = place.last,
            edited = pair != null && studio?.isEdited(pair) == true,
            canUndo = pair != null && studio?.canUndo(pair) == true,
            progress = ofFrom ?: to?.let { studio?.progress(it.videoId) },
            ofNext = ofFrom == null,
            queue = studio?.queueAnalysis(),
            unsaved = studio?.unsaved(),
            now = { pair?.let { studio?.heardSec(it) } },
        )
    }

    suspend fun outlook(): MixOutlook {
        val place = place(0)
        val to = place?.to
        return when {
            place == null -> MixOutlook.NOTHING_PLAYS
            place.heard -> MixOutlook.MIXING
            to == null -> MixOutlook.NOTHING_NEXT
            studio?.facts(place.from.videoId) == null || studio?.facts(to.videoId) == null -> MixOutlook.NOT_ANALYSED
            else -> MixOutlook.PLANNED
        }
    }

    /** As [TransitionStudio.place]. */
    suspend fun move(pair: SongPair, outgoing: Boolean, bySec: Double, step: MoveStep): MoveHeld? = studio?.place(pair, positionIn(pair), outgoing, bySec, step)

    /** As [TransitionStudio.draw]. */
    suspend fun draw(pair: SongPair, change: DrawingChange): DrawingRefusal? = studio?.draw(pair, change, positionIn(pair))

    fun analyseQueue(on: Boolean) {
        studio?.analyseQueue(on)
    }

    suspend fun change(pair: SongPair, change: TransitionChange) {
        studio?.change(pair, change, positionIn(pair))
    }

    /** Plays the playing song on from shortly before its mix with the next one. False when that can't be. */
    suspend fun hear(pair: SongPair): Boolean {
        preview?.cancelAndJoin() // it has the player go on first, or both would press play
        val from = if (isNext(pair)) studio?.hearFrom(pair, position(0)) else null
        val long = player.getPlayerDuration()
        // it took a moment, and the user may have gone on
        if (from == null || long <= 0 || !isNext(pair)) return false
        player.onPlayerEvent(PlayerEvent.UpdateProgress((from * 100_000 / long).toFloat()))
        turn(true)
        return true
    }

    private fun isNext(pair: SongPair) = place(0)?.let { !it.heard && it.pair == pair } == true

    /** As [TransitionStudio.preview]. The app's own playback waits meanwhile, and a preview from before ends. */
    suspend fun preview(pair: SongPair, at: (Double) -> Unit): Boolean =
        coroutineScope {
            val before = preview
            preview = coroutineContext.job
            withContext(NonCancellable) { before?.cancelAndJoin() }
            val studio = studio ?: return@coroutineScope false
            val resume = player.controlState.value.isPlaying
            try {
                if (resume) turn(false)
                alone(studio, pair, at)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false // no room left for the songs, for one
            } finally {
                if (resume) turn(true)
            }
        }

    /** The preview, until the user has the player go on meanwhile: both would be heard at once. */
    private suspend fun alone(studio: TransitionStudio, pair: SongPair, at: (Double) -> Unit): Boolean =
        coroutineScope {
            val previewing = async { studio.preview(pair, at) }
            val watching =
                launch {
                    player.controlState.first { !it.isPlaying }
                    player.controlState.first { it.isPlaying }
                    previewing.cancel()
                }
            try {
                previewing.await()
            } catch (e: CancellationException) {
                ensureActive()
                true
            } finally {
                watching.cancel()
            }
        }

    /** Waits until the player did it: the next preview goes by what it says. */
    private suspend fun turn(playing: Boolean) =
        withContext(NonCancellable) {
            if (player.controlState.value.isPlaying != playing) {
                player.onPlayerEvent(PlayerEvent.PlayPause)
                withTimeoutOrNull(1.seconds) { player.controlState.first { it.isPlaying == playing } }
            }
        }

    /** The first song's position; a song that isn't playing yet starts at 0. */
    private fun position(ahead: Int) = if (ahead == 0) player.getProgress().coerceAtLeast(0) / 1000.0 else 0.0

    /** As [overview] has it: only the playing song's own mix has a position, not another one of a song that is queued twice. */
    private fun positionIn(pair: SongPair) = if (isNext(pair)) position(0) else 0.0

    private companion object {
        const val LOOK_AGAIN_MS = 500L

        /** Less than this before a mix the player plans another one. */
        const val TOO_LATE_SEC = 4.5

        /** Further back than a position ever is by itself. */
        const val BACK_SEC = 2.0
    }
}
