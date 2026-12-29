/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.ScanResult
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.SourceLogin
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.account.SourceAccount
import org.simpmusic.fork.sources.model.SourceKey
import java.io.IOException

/** What is known about one of the user's sources. [scanned] counts the files read so far while [scanning]. */
data class SourceState(
    val account: SourceAccount,
    val source: MusicSource?,
    val scanning: Boolean = false,
    val scanned: Int = 0,
    val scanTotal: Int = 0,
    val problem: String? = null,
    /** Folders the last scan couldn't open; what they had before is still there. */
    val skippedFolders: Int = 0,
) {
    val needsLogin: Boolean get() = source == null
}

/**
 * The sources the user has added, for the screens: adding, changing, removing, and keeping the ones that
 * look through files up to date. Empty, and doing nothing at all, until there is one.
 */
class OwnSources(
    private val sources: Sources,
    private val streams: OwnStreams,
    private val scope: CoroutineScope,
    /** For whoever keeps something of a source that the user removes. */
    private val onRemoved: suspend (String) -> Unit = {},
) {
    private val states = MutableStateFlow<List<SourceState>>(emptyList())
    private val started = Mutex()
    private var isStarted = false
    private val scans = HashMap<String, Job>()
    private val watches = HashMap<String, Job>()
    private val changes = MutableStateFlow(0)

    /** Counts the scans that found nothing new. */
    private val idleScans = MutableStateFlow(0)

    val all: StateFlow<List<SourceState>> = states.asStateFlow()

    /** Goes up when songs may have come or gone, so lists load again. */
    val version: StateFlow<Int> get() = changes

    /** Goes up with [version], and also after a scan that found nothing new: what was read while it ran may not have been all. */
    val versionAndScans: Flow<Int> get() = combine(changes, idleScans) { version, scans -> version + scans }

    /** For when other songs are to be shown although no source changed. */
    fun refresh() = changes.update { it + 1 }

    /** Reads what was added before, and lets the sources that look through files look for new ones. Does that once. */
    suspend fun start() = started.withLock {
        if (isStarted) return@withLock
        states.value = sources.all().map { SourceState(it.account, it.source) }
        isStarted = true
        changes.update { it + 1 }
        states.value.forEach { state ->
            state.source?.let(::watch)
            scan(state.account.id)
        }
    }

    /** Tries [login] and keeps it when it works; else throws a [SourceException] and nothing changes. */
    suspend fun add(login: SourceLogin, replaces: SourceAccount? = null): MusicSource {
        val added = sources.add(login, replaces)
        streams.forget()
        val account = sources.all().first { it.account.id == added.info.id }.account
        withContext(NonCancellable) { stop(account.id) } // it is kept by now, so it must also show
        states.update { old ->
            val new = SourceState(account, added)
            if (old.any { it.account.id == account.id }) old.map { if (it.account.id == account.id) new else it } else old + new
        }
        changes.update { it + 1 }
        watch(added)
        scan(account.id)
        return added
    }

    /** Goes on to its end once begun. */
    suspend fun remove(id: String) = withContext(NonCancellable) {
        stop(id)
        try {
            sources.remove(id)
        } catch (e: SourceException) {
            change(id) { it.copy(problem = e.message) }
            states.value.find { it.account.id == id }?.source?.let(::watch)
            return@withContext
        }
        onRemoved(id)
        streams.forget()
        states.update { old -> old.filterNot { it.account.id == id } }
        changes.update { it + 1 }
    }

    /** Music that is on this device anyway has nothing to keep. */
    fun canKeep(key: SourceKey): Boolean = states.value.any { it.account.id == key.source && it.account.kind != SourceKind.Device }

    /** After the app itself changed what a source lists, such as its playlists. */
    fun listsChanged() = changes.update { it + 1 }

    /** Asks the source whether it is there; the answer shows in [all]. */
    suspend fun check(id: String): Boolean {
        val source = states.value.find { it.account.id == id }?.source ?: return false
        return try {
            source.check()
            change(id) { it.copy(problem = null) }
            true
        } catch (e: SourceException) {
            change(id) { it.copy(problem = e.message) }
            false
        }
    }

    /** Looks for new, changed and removed files. Nothing for a server, which knows its own music. */
    fun scan(id: String) {
        val scan = states.value.find { it.account.id == id }?.source?.scan ?: return
        synchronized(scans) {
            if (scans[id]?.isActive == true) return
            scans[id] = scope.launch {
                val watching = launch {
                    scan.progress.collect { now -> change(id) { it.copy(scanning = true, scanned = now.done, scanTotal = now.total) } }
                }
                var result: ScanResult? = null
                var problem: String? = null
                try {
                    result = scan.run()
                } catch (e: IOException) {
                    problem = if (e is SourceException) e.message else "This device's storage can't be read or written"
                } finally {
                    // Waited for: a late report of progress would leave it scanning for ever.
                    withContext(NonCancellable) { watching.cancelAndJoin() }
                    change(id) { it.copy(scanning = false, problem = problem, skippedFolders = result?.skippedFolders?.size ?: 0) }
                }
                // A scan that failed may have found a part, so it counts as a change.
                if (result?.changed != false) changes.update { it + 1 } else idleScans.update { it + 1 }
            }
        }
    }

    private fun watch(source: MusicSource) {
        val id = source.info.id
        val moved = source.scan?.changes ?: return
        val watching = scope.launch {
            moved.collectLatest {
                // A running scan has listed its folders already: wait for it, then look once more.
                synchronized(scans) { scans[id] }?.join()
                scan(id)
            }
        }
        synchronized(watches) { watches.put(id, watching)?.cancel() }
    }

    /** Waits for the scan's end: it still writes down what it found. */
    private suspend fun stop(id: String) {
        synchronized(watches) { watches.remove(id) }?.cancelAndJoin()
        synchronized(scans) { scans.remove(id) }?.cancelAndJoin()
    }

    private fun change(id: String, edit: (SourceState) -> SourceState) =
        states.update { old -> old.map { if (it.account.id == id) edit(it) else it } }
}
