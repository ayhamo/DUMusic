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

package com.maxrave.domain.fork

import com.maxrave.domain.data.model.browse.album.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Takes back what the user last did to the queue: songs added, removed or moved.
 *
 * The rule is Metrolist's (QueueUndo, https://github.com/MetrolistGroup/Metrolist, GPL-3.0): an undo is
 * offered only while the queue is still as that change left it. A radio dropping played songs or adding
 * new ones does not count against it. The code is ours.
 *
 * [scope] runs on one thread, the one the queue is used from.
 */
class QueueUndo(
    private val queue: EditableQueue,
    private val scope: CoroutineScope,
    private val settleMs: Long = SETTLE_MS,
) {
    private class Step(
        val before: List<Track>,
        val after: List<Track>,
        val change: QueueChange<Track>,
    )

    private val steps = MutableStateFlow<List<Step>>(emptyList())
    private var before: List<Track>? = null
    private var settling: Job? = null

    /** Whether the last change can still be taken back. */
    val available: Flow<Boolean> =
        combine(steps, queue.tracks) { steps, now -> steps.lastOrNull()?.changeIn(now) != null }.distinctUntilChanged()

    /**
     * Runs [edit], which changes the queue, and remembers what it changed. It outlives the sheet that
     * asked. Edits in quick succession are one change: dragging a row moves it one place at a time.
     */
    fun change(edit: suspend () -> Unit): Job =
        scope.launch {
            val start = before ?: queue.tracks.first().also { before = it }
            settling?.cancel()
            try {
                edit()
            } finally {
                settling?.cancel()
                settling = scope.launch { remember(start) }
            }
        }

    fun undo() {
        val step = steps.value.lastOrNull() ?: return
        steps.update { it.dropLast(1) }
        scope.launch {
            when (val change = step.changeIn(queue.tracks.first()) ?: return@launch) {
                is QueueChange.Added -> takeOut(change)
                is QueueChange.Removed -> change.songs.forEachIndexed { i, song -> putBack(song, change.at + i) }
                is QueueChange.Moved -> queue.move(change.to, change.from)
            }
        }
    }

    /** The player answers a moment later, and with shuffle on it decides where a new song goes. */
    private suspend fun remember(start: List<Track>) {
        delay(settleMs)
        before = null
        val now = queue.tracks.first()
        val change = QueueChange.between(start, now) { it.videoId } ?: return
        val last = steps.value.lastOrNull()
        val whole = last?.let { joined(it, start, now, change) }
        steps.update { if (whole != null) it.dropLast(1) + whole else (it + Step(start, now, change)).takeLast(MOST_STEPS) }
    }

    /** A slow drag of one song is one move: together the steps move just that song. */
    private fun joined(
        last: Step,
        start: List<Track>,
        now: List<Track>,
        change: QueueChange<Track>,
    ): Step? {
        if (last.change !is QueueChange.Moved || change !is QueueChange.Moved) return null
        if (last.after != start) return null
        val whole = QueueChange.between(last.before, now) { it.videoId } as? QueueChange.Moved ?: return null
        return Step(last.before, now, whole)
    }

    private fun Step.changeIn(now: List<Track>): QueueChange<Track>? =
        QueueChange.droppedSince(after.map { it.videoId }, now.map { it.videoId })?.let(change::shifted)

    private suspend fun takeOut(added: QueueChange.Added) {
        for (at in added.at + added.count - 1 downTo added.at) {
            // Taking the playing song out would cut it off.
            if (at == queue.playingAt()) continue
            val size = queue.tracks.first().size
            queue.remove(at)
            awaitSize(size - 1)
        }
    }

    private suspend fun putBack(
        song: Track,
        at: Int,
    ) {
        val old = queue.tracks.first()
        queue.insertNext(song)
        awaitSize(old.size + 1)
        // Long enough for the player to answer: with shuffle on, it moves the new song elsewhere.
        delay(settleMs)
        val landed = QueueChange.between(old, queue.tracks.first()) { it.videoId } as? QueueChange.Added ?: return
        if (landed.at != at) queue.move(landed.at, at)
    }

    private suspend fun awaitSize(size: Int) {
        withTimeoutOrNull(ANSWER_MS) { queue.tracks.first { it.size == size } }
        withTimeoutOrNull(ANSWER_MS) { while (queue.playerSize() != size) delay(20) }
    }

    private companion object {
        const val SETTLE_MS = 400L
        const val ANSWER_MS = 2_000L
        const val MOST_STEPS = 20
    }
}

/** What [QueueUndo] needs of the player's queue. */
interface EditableQueue {
    val tracks: Flow<List<Track>>

    fun playingAt(): Int

    /** Songs the player itself holds: it follows [tracks] a moment later. */
    fun playerSize(): Int

    suspend fun insertNext(song: Track)

    fun remove(at: Int)

    suspend fun move(
        from: Int,
        to: Int,
    )
}
