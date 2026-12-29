/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.mix

import androidx.lifecycle.viewModelScope
import com.maxrave.domain.fork.BestMix
import com.maxrave.domain.fork.DrawingChange
import com.maxrave.domain.fork.MoveStep
import com.maxrave.domain.fork.QueueTransitions
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionStudio
import com.maxrave.domain.fork.automixOn
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.ControlState
import com.maxrave.domain.mediaservice.handler.PlayerEvent
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.core.component.inject
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.transition_preview_failed

/** The mixes between the playing song and the ones after it, one pair at a time. */
class TransitionViewModel : BaseViewModel() {
    private val settings: DataStoreManager by inject()
    private val transitions = QueueTransitions(mediaPlayerHandler)
    private val shown = MutableStateFlow(OverviewState())
    private val playedAt = MutableStateFlow<Double?>(null)

    internal val state: StateFlow<OverviewState> = shown

    /** Where the preview is, or else the player, in seconds from the mix's start; null when it plays neither song. */
    internal val at: StateFlow<Double?> = playedAt

    internal val control: StateFlow<ControlState> = mediaPlayerHandler.controlState

    private val asks = Channel<Unit>(Channel.CONFLATED)

    /** How far on from the pair that is shown the next answer is to be. */
    private var stepsOn = 0

    /** Something was done to the picture since the last answer. */
    private var changed = false
    private var following: Job? = null
    private var playing: Job? = null
    private var saying: Job? = null

    /** Follows the player and the queue until [closed]. */
    internal fun opened() {
        following?.cancel()
        stepsOn = 0
        shown.update {
            OverviewState(customize = it.customize, repeatFrom = it.repeatFrom, repeatEvery = it.repeatEvery, sorting = it.sorting)
        }
        TransitionStudio.show(true)
        following =
            viewModelScope.launch {
                launch { transitions.follow() }
                launch {
                    merge(transitions.changes, transitions.heard, settings.automixOn, BestMix.canRestore(mediaPlayerHandler))
                        .collect { asks.trySend(Unit) }
                }
                launch {
                    while (true) {
                        asks.receive()
                        shown.subscriptionCount.first { it > 0 } // one look waits while the app is in the background
                        wake()
                        look()
                    }
                }
                launch {
                    shown.subscriptionCount.first { it > 0 } // the sheet begins to watch a moment after it opens
                    shown.subscriptionCount
                        .map { it > 0 }
                        .distinctUntilChanged()
                        .collect { seen -> if (seen) wake() else TransitionStudio.rest() }
                }
                while (true) {
                    shown.subscriptionCount.first { it > 0 } // not while the app is in the background
                    tell()
                    delay(TELL_MS)
                }
            }
    }

    internal fun closed() {
        following?.cancel()
        following = null
        stop()
        shown.update { it.copy(asked = null) }
        TransitionStudio.show(false)
    }

    /** After [TransitionStudio.rest]: what the overview needs is made and read again. */
    private fun wake() {
        if (!TransitionStudio.detailed) TransitionStudio.show(true)
    }

    private suspend fun look() {
        val by = stepsOn
        stepsOn = 0
        val anew = changed
        changed = false
        val before = shown.value
        val next = transitions.overview(before.pair, before.steps, by)
        val canSort = settings.automixOn.first() && BestMix.sorter != null
        val canRestore = BestMix.canRestore(mediaPlayerHandler).first()
        shown.update { it.after(next, anew).copy(canSort = canSort, canRestore = canRestore) }
        tell()
    }

    /** Where the player is now. */
    private fun tell() {
        val state = shown.value
        val at = state.overview?.at(mediaPlayerHandler.nowPlaying.value?.mediaId, mediaPlayerHandler.getProgress() / 1000.0)
        val heard = state.overview?.isHeard(at) == true
        if (heard != state.heard) shown.update { it.copy(heard = heard) }
        if (state.preview == OverviewState.Preview.NONE) playedAt.value = at
    }

    internal fun step(by: Int) {
        stop()
        stepsOn += by
        asks.trySend(Unit)
    }

    /** [change], after a question where it would replace what was drawn by hand. */
    internal fun ask(change: TransitionChange) {
        val replaced = shown.value.picture?.let { drawingsReplaced(it, change) } ?: 0
        if (replaced == 0) {
            put(change)
        } else {
            shown.update { it.copy(asked = OverviewState.Asked(change, several = replaced > 1)) }
        }
    }

    internal fun answer(yes: Boolean) {
        val asked = shown.value.asked ?: return
        shown.update { it.copy(asked = null) }
        if (yes) put(asked.change)
    }

    internal fun put(change: TransitionChange) = edit { transitions.change(it, change) }

    /** Makes a lane's curves points and takes up the first of them. */
    internal fun start(lane: String) = draw(DrawingChange.Start(lane), line = drawnCurves[lane]?.first())

    internal fun draw(
        change: DrawingChange,
        line: String? = shown.value.line,
    ) = edit { pair ->
        val refused = transitions.draw(pair, change)
        if (refused != null) {
            say(refusal(refused))
        } else {
            shown.update { if (it.pair == pair) it.copy(line = line, point = it.point.takeIf { change is DrawingChange.Line }) else it }
        }
    }

    internal fun move(
        outgoing: Boolean,
        bySec: Double,
        step: MoveStep,
    ) = edit { pair ->
        val why = transitions.move(pair, outgoing, bySec, step)
        if (why != null) {
            say(held(why))
        } else {
            shown.update { it.copy(said = null, isNudged = step == MoveStep.NUDGE && it.pair == pair) }
        }
    }

    /** A song under the finger, as far as it went; null once it is let go. */
    internal fun dragging(
        outgoing: Boolean,
        bySec: Double?,
    ) {
        val picture = shown.value.picture ?: return
        val pull = bySec?.let { pulled(picture, outgoing, it) }
        shown.update { it.copy(moving = pull?.let { to -> Moving(outgoing, to.by, to.held) }) }
    }

    /** Does [work] for the pair that is shown, then looks what has become of its mix. */
    private fun edit(work: suspend (SongPair) -> Unit) {
        stop()
        val pair = shown.value.pair ?: return
        shown.update { it.copy(isNudged = false) }
        viewModelScope.launch {
            try {
                work(pair)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                makeToast(e.message ?: e.toString())
            }
            changed = true
            asks.trySend(Unit)
        }
    }

    /** Takes up a curve; without one the songs can be moved again. */
    internal fun pick(curve: String?) = shown.update { it.copy(line = curve, point = null) }

    internal fun select(point: CurvePoint?) = shown.update { it.copy(point = point) }

    internal fun deletePoint() {
        val point = shown.value.point ?: return
        draw(DrawingChange.Delete(point.curve, point.outgoing, point.index))
    }

    internal fun repeatFrom(at: Double) = shown.update { it.copy(repeatFrom = at) }

    internal fun repeatEvery(length: Double) = shown.update { it.copy(repeatEvery = length) }

    internal fun repeat() {
        val state = shown.value
        draw(DrawingChange.Repeat(state.line ?: return, state.repeatFrom, state.repeatEvery))
    }

    internal fun customize() = shown.update { it.copy(customize = !it.customize) }

    /** Shows [what] in the note's place for a while. */
    internal fun say(what: Said) {
        saying?.cancel()
        shown.update { it.copy(said = what) }
        saying =
            viewModelScope.launch {
                delay(SAID_FOR_MS)
                shown.update { it.copy(said = null) }
            }
    }

    internal fun sort() = order { queueUndo.sortBest(mediaPlayerHandler) }

    internal fun restore() = order { queueUndo.restoreOrder(mediaPlayerHandler).said }

    private fun order(work: suspend () -> Said?) {
        if (shown.value.sorting) return
        shown.update { it.copy(sorting = true, ordered = null) }
        viewModelScope.launch {
            var did: Said? = null
            try {
                did = work()
            } finally {
                shown.update { it.copy(sorting = false, ordered = did) }
                asks.trySend(Unit)
            }
        }
    }

    internal fun analyse(on: Boolean) {
        transitions.analyseQueue(on)
        asks.trySend(Unit)
    }

    /** The button on the window: the player's own near the mix, or else the mix alone. */
    internal fun press() {
        val state = shown.value
        val pair = state.pair ?: return
        when {
            state.isNear(playedAt.value) -> viewModelScope.launch { mediaPlayerHandler.onPlayerEvent(PlayerEvent.PlayPause) }
            state.hearing -> Unit
            state.preview != OverviewState.Preview.NONE -> stop()
            !state.canPreview -> Unit
            state.steps == 0 -> hear(pair)
            else -> play(pair)
        }
    }

    /** The player itself goes to shortly before the mix, which is ready by then. */
    private fun hear(pair: SongPair) {
        shown.update { it.copy(hearing = true) }
        playing =
            viewModelScope.launch {
                val went =
                    try {
                        transitions.hear(pair)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        false
                    }
                if (!went) makeToast(getString(Res.string.transition_preview_failed))
                shown.update { it.copy(hearing = false) }
            }
    }

    /** The app's own playback waits while the preview plays. */
    private fun play(pair: SongPair) {
        shown.update { it.copy(preview = OverviewState.Preview.PREPARING) }
        playedAt.value = null
        playing =
            viewModelScope.launch {
                val played =
                    transitions.preview(pair) { at ->
                        if (isActive) {
                            playedAt.value = at
                            shown.update { it.copy(preview = OverviewState.Preview.PLAYING) }
                        }
                    }
                if (!played) makeToast(getString(Res.string.transition_preview_failed))
                shown.update { it.copy(preview = OverviewState.Preview.NONE) }
            }
    }

    private fun stop() {
        playing?.cancel()
        playing = null
        shown.update { it.copy(preview = OverviewState.Preview.NONE, hearing = false) }
    }

    private companion object {
        const val TELL_MS = 50L
        const val SAID_FOR_MS = 6000L
    }
}
