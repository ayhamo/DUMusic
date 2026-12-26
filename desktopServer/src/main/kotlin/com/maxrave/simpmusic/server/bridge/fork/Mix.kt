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
import com.maxrave.domain.fork.MixFiles
import com.maxrave.domain.fork.MixImport
import com.maxrave.domain.fork.QueueTransition
import com.maxrave.domain.fork.QueueTransitions
import com.maxrave.domain.fork.QueueUndo
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.mediaservice.handler.MediaPlayerHandler
import com.maxrave.domain.repository.SongRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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
) {
    private val transitions = QueueTransitions(handler)
    private val files = MixFiles(songs)

    /** The file read last: what the app's dialog is about. */
    @Volatile
    private var file: MixImport? = null

    /** What the queue's buttons and the transition sheet show may be another now. */
    val changes: Flow<Any?> = merge(transitions.changes, dataStore.automixV2, BestMix.canRestore(handler)).flowOn(Dispatchers.Main)

    suspend fun isOffered(): Boolean = dataStore.automixV2.first() && BestMix.sorter != null

    suspend fun canRestore(): Boolean = withContext(Dispatchers.Main) { BestMix.canRestore(handler).first() }

    /** False when too few of the coming songs are analysed. */
    suspend fun sort(): Boolean = inQueue { BestMix.sort(handler) }

    suspend fun restore() = inQueue { BestMix.restore(handler) }

    /** Every new order of the queue goes through its undo here. */
    private suspend fun <T> inQueue(edit: suspend () -> T): T {
        val result = CompletableDeferred<Result<T>>()
        undo.change { result.complete(runCatching { edit() }) }
        return result.await().getOrThrow()
    }

    suspend fun look(ahead: Int): QueueTransition? = withContext(Dispatchers.Main) { transitions.look(ahead) }

    suspend fun change(pair: SongPair, change: TransitionChange) = withContext(Dispatchers.Main) { transitions.change(pair, change) }

    suspend fun move(pair: SongPair, ahead: Int, outgoing: Boolean, bySec: Double, exact: Boolean): Boolean =
        withContext(Dispatchers.Main) { transitions.move(pair, ahead, outgoing, bySec, exact) }

    /** Plays the transition by itself for as long as this is collected. */
    fun preview(pair: SongPair): Flow<PreviewStep> =
        channelFlow {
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

    /** False when there are no mixes; null when the file can't be written. */
    suspend fun export(path: String): Boolean? = files.export { File(path).writeText(it) }

    /** The songs of the file read last, and its name. */
    suspend fun imported(): Pair<List<Track>, String?>? = file?.let { files.tracks(it) to it.name }

    private companion object {
        const val STEP_MS = 40L
    }
}
