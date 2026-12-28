/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.fork.BestMix
import com.maxrave.domain.fork.BestMixResult
import com.maxrave.domain.fork.DrawingChange
import com.maxrave.domain.fork.DrawingRefusal
import com.maxrave.domain.fork.MixFiles
import com.maxrave.domain.fork.MixImport
import com.maxrave.domain.fork.MixOutlook
import com.maxrave.domain.fork.MixOverview
import com.maxrave.domain.fork.MoveHeld
import com.maxrave.domain.fork.MoveStep
import com.maxrave.domain.fork.QueueTransitions
import com.maxrave.domain.fork.QueueUndo
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionStudio
import com.maxrave.domain.fork.automixOn
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.repository.SongRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** How far a preview is. [Preparing] is told time and again, so that an app that left is noticed. */
internal sealed interface PreviewStep {
    data object Preparing : PreviewStep

    /** In seconds from the mix's start. */
    data class Playing(val at: Double) : PreviewStep

    data object Failed : PreviewStep
}

/** Best Mix, the transitions of the queue and the mix files. The player is used on its own thread. */
internal class Mix(
    private val handler: MediaPlayerHandler,
    private val dataStore: DataStoreManager,
    private val undo: QueueUndo,
    songs: SongRepository,
    scope: CoroutineScope,
) {
    private val transitions = QueueTransitions(handler)
    private val files = MixFiles(songs)

    init {
        scope.launch(Dispatchers.Main) { transitions.follow() }
    }

    /** The file read last: what the app's dialog is about. */
    @Volatile
    private var file: MixImport? = null

    /** What the queue's buttons and the transition sheet show may be another now. */
    val changes: Flow<Any?> = merge(transitions.changes, transitions.heard, dataStore.automixOn, BestMix.canRestore(handler)).flowOn(Dispatchers.Main)

    suspend fun isOffered(): Boolean = dataStore.automixOn.first() && BestMix.sorter != null

    suspend fun canRestore(): Boolean = withContext(Dispatchers.Main) { BestMix.canRestore(handler).first() }

    suspend fun sort(): BestMixResult = undo.changed { BestMix.sort(handler) }

    /** False when a mix is playing. */
    suspend fun restore(): Boolean = undo.changed { BestMix.restore(handler) }

    /** The [hear] that still makes its mix ready. Used on the player's thread. */
    private var hearing: Job? = null

    /** The user did something else: the player may not jump any more. The app only stops waiting for the answer. */
    private suspend fun <T> instead(work: suspend () -> T): T =
        withContext(Dispatchers.Main) {
            hearing?.cancel()
            work()
        }

    /** The app opened or closed the overview. */
    suspend fun shown(on: Boolean) = instead { TransitionStudio.show(on) }

    /** As [QueueTransitions.overview], and its [MixOverview.heardSec]: that asks the player, which may be asked only where it is also closed. */
    suspend fun look(of: SongPair?, steps: Int, by: Int): Pair<MixOverview, Double?>? {
        suspend fun seen() = transitions.overview(of, steps, by)?.let { it to it.heardSec }
        return if (by != 0) instead { seen() } else withContext(Dispatchers.Main) { seen() }
    }

    suspend fun outlook(): MixOutlook = withContext(Dispatchers.Main) { transitions.outlook() }

    suspend fun draw(pair: SongPair, change: DrawingChange): DrawingRefusal? = instead { transitions.draw(pair, change) }

    fun analyseQueue(on: Boolean) = transitions.analyseQueue(on)

    suspend fun change(pair: SongPair, change: TransitionChange) = instead { transitions.change(pair, change) }

    suspend fun move(pair: SongPair, outgoing: Boolean, bySec: Double, step: MoveStep): MoveHeld? =
        instead { transitions.move(pair, outgoing, bySec, step) }

    /** As [QueueTransitions.hear]; false too when the user did something else before the mix was ready. */
    suspend fun hear(pair: SongPair): Boolean =
        withContext(Dispatchers.Main) {
            hearing?.cancel()
            val going = async { transitions.hear(pair) }
            hearing = going
            try {
                going.await()
            } catch (e: CancellationException) {
                ensureActive()
                false
            }
        }

    /** Plays the transition by itself for as long as this is collected. */
    fun preview(pair: SongPair): Flow<PreviewStep> =
        channelFlow {
            hearing?.cancel()
            var step: PreviewStep = PreviewStep.Preparing
            val telling =
                launch {
                    while (isActive) {
                        send(step)
                        delay(STEP_MS)
                    }
                }
            val played = transitions.preview(pair) { step = PreviewStep.Playing(it) }
            telling.cancel()
            if (!played) send(PreviewStep.Failed)
        }.buffer(Channel.CONFLATED).flowOn(Dispatchers.Main)

    /** Null when the file at [path] can't be read. */
    suspend fun import(path: String): MixFiles.Imported? = files.import { File(path).readText() }?.also { file = it.file }

    suspend fun save(replace: Boolean): MixFiles.Imported? = file?.let { files.save(it, replace) }

    /** All mixes, or only [pair]'s. False when there are none; null when the file can't be written. */
    suspend fun export(path: String, pair: SongPair?): Boolean? = files.export(pair) { File(path).writeText(it) }

    /** The songs of the file read last, and its name. */
    suspend fun imported(): Pair<List<Track>, String?>? = file?.let { files.tracks(it) to it.name }

    private companion object {
        const val STEP_MS = 40L
    }
}
