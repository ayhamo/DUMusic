/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.ownmusic.kept

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.SourceKind
import org.simpmusic.fork.sources.media.StreamQuality
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SourceKey
import org.simpmusic.fork.sources.model.SourceSong
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * The user's own music that stays on this device: songs, albums and playlists of a server or network
 * folder, kept in step with it. Does nothing until something is to be kept.
 */
class KeptMusic(
    folder: File,
    private val fetcher: FileFetcher,
    /** Null while it may fetch, else what it waits for. */
    private val gate: Flow<KeptWait?>,
    /** Emits when songs of a source may have come or gone. */
    private val sourcesChanged: Flow<Int>,
    private val scope: CoroutineScope,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val sourceOf: suspend (SourceKey) -> MusicSource?,
) {
    private class Work(val working: Boolean = false, val waiting: KeptWait? = null, val problem: String? = null, /** How many requests it has dealt with. */ val served: Int = 0)

    private val lists = KeptLists(File(folder, "kept.json"))
    private val songs = KeptFiles(File(folder, "songs"))
    private val covers = KeptFiles(File(folder, "covers"))
    private val work = MutableStateFlow(Work())
    private val due: MutableSet<SourceKey> = ConcurrentHashMap.newKeySet()
    private val wake = Channel<Unit>(Channel.CONFLATED)
    private val asked = AtomicInteger(1)
    private var engine: Job? = null

    val state: StateFlow<KeptState> = combine(lists.all, songs.all, work) { lists, _, work ->
        KeptState(lists.map(::progress), songs.bytes, work.working, work.waiting, work.problem)
    }.stateIn(scope, SharingStarted.Eagerly, KeptState(lists.all.value.map(::progress), songs.bytes))

    /** The kept lists alone, for whoever shows them as a library. */
    val all: StateFlow<List<KeptList>> get() = lists.all

    /** Changes whenever a song came or went. */
    val files: StateFlow<Map<String, KeptFiles.Entry>> get() = songs.all

    /** Starts keeping up with the sources, once. */
    @Synchronized
    fun start() {
        if (engine != null) return
        engine = scope.launch {
            launch { sourcesChanged.drop(1).collect { syncFolders() } }
            gate.distinctUntilChanged().collectLatest { waiting ->
                work.value = Work(waiting = waiting)
                if (waiting == null) keepUp()
            }
        }
    }

    /** Waits until everything is done that can be done now. */
    suspend fun awaitIdle() {
        work.first { !it.working && (it.waiting != null || it.served >= asked.get()) }
    }

    fun song(key: SourceKey): File? = songs.findOnDisk(key)?.file

    /** What is known of a song that is kept here. */
    fun about(key: SourceKey): SourceSong? = if (has(key)) all.value.firstNotNullOfOrNull { list -> list.songs.find { it.key == key } } else null

    fun cover(key: SourceKey): File? = covers.findOnDisk(key)?.file

    fun has(key: SourceKey): Boolean = songs.find(key) != null

    fun isKept(key: SourceKey): Boolean = when (key.kind) {
        ItemKind.Song -> lists.all.value.any { list -> list.wanted.any { it.key == key } }
        else -> lists.all.value.any { it.key == key }
    }

    /** [list] is what the screen already knows about it; the rest is asked for. */
    suspend fun keep(list: KeptList) = told {
        lists.edit { old ->
            val back = if (list.key.kind == ItemKind.Song) old.map { it.copy(without = it.without - list.key) } else old
            if (back.any { it.key == list.key || (list.key.kind == ItemKind.Song && it.wanted.any { song -> song.key == list.key }) }) back else back + list
        }
        sync(list.key)
    }

    /** Takes a list, or a song out of every list it is in, off this device. */
    suspend fun remove(key: SourceKey) = told {
        lists.edit { old ->
            old.filterNot { it.key == key }.map { list ->
                if (key.kind == ItemKind.Song && list.songs.any { it.key == key }) list.copy(without = list.without + key) else list
            }
        }
        sweep()
    }

    /** For a source the user removed. */
    suspend fun removeSource(id: String) = told {
        lists.edit { old -> old.filterNot { it.key.source == id } }
        sweep()
    }

    suspend fun removeAll() = told {
        lists.clear()
        sweep()
    }

    /** What the user asked for either happens or its problem shows in [state]. */
    private suspend fun told(act: suspend () -> Unit) {
        try {
            act()
        } catch (e: SourceException) {
            work.update { Work(it.working, it.waiting, e.message, it.served) }
        }
    }

    /** Compares with the source now, not only when it is time to. */
    fun sync(key: SourceKey? = null) {
        ask(if (key == null) lists.all.value.map { it.key } else listOf(key))
    }

    /** Goes on with what is overdue or missing, without reading lists again that were just compared. */
    fun goOn() = ask(emptyList())

    private suspend fun syncFolders() {
        val folders = lists.all.value.map { it.key }.filter { sourceOf(it)?.info?.kind in FOLDERS }
        if (folders.isNotEmpty()) ask(folders)
    }

    private fun ask(keys: List<SourceKey>) {
        due += keys
        asked.incrementAndGet()
        wake.trySend(Unit)
    }

    private suspend fun keepUp() {
        while (true) {
            val good = pass()
            withTimeoutOrNull(if (good) REFRESH_MS else RETRY_MS) { wake.receive() }
        }
    }

    /** Compares what is due and fetches what is missing, until nothing is left that hasn't been tried. */
    private suspend fun pass(): Boolean {
        val serving = asked.get()
        val compared = HashSet<SourceKey>()
        val tried = HashSet<SourceKey>()
        val silent = HashSet<String>()
        val versions = HashMap<String, String>()
        var problem: String? = null

        /** Whether it is worth going on. */
        suspend fun attempt(key: SourceKey, act: suspend () -> Unit): Boolean = try {
            act()
            true
        } catch (e: SourceException) {
            problem = e.message
            // Asking a server that is off for each of a thousand songs would take hours.
            if (e.problem == Problem.Unreachable || e.problem == Problem.Login) synchronized(silent) { silent += key.source }
            e.problem != Problem.Space
        }
        if (lists.all.value.isNotEmpty()) work.value = Work(working = true)
        var goOn = true
        while (goOn) {
            val list = lists.all.value.find { it.key !in compared && it.key.source !in silent && isDue(it) }
            if (list != null) {
                compared += list.key
                goOn = attempt(list.key) {
                    compare(list)
                    due -= list.key
                }
                continue
            }
            val missing = missing(versions).filter { it.key !in tried && it.key.source !in silent }.take(AT_ONCE)
            if (missing.isEmpty()) break
            tried += missing.map { it.key }
            goOn = coroutineScope {
                val done = missing.map { song -> MutableStateFlow(true).also { done -> launch { done.value = attempt(song.key) { fetch(song) } } } }
                done
            }.all { it.value }
        }
        if (goOn) {
            for (cover in missingCovers()) {
                // Looked at each time: the server may have gone silent at the cover before.
                if (cover.source in silent) continue
                if (!attempt(cover) { fetchCover(cover) }) break
            }
        }
        work.value = Work(problem = problem.takeIf { missing(versions).isNotEmpty() || silent.isNotEmpty() }, served = serving)
        return problem == null
    }

    private fun isDue(list: KeptList) = list.key in due || nowMs() - list.syncedAtMs !in 0 until REFRESH_MS

    private suspend fun compare(list: KeptList) {
        val source = source(list.key)
        val read = try {
            source.read(list.key)
        } catch (e: SourceException) {
            if (e.problem != Problem.NotFound) throw e
            change(list.key) { it.copy(gone = true, syncedAtMs = nowMs()) }
            return
        }
        change(list.key) { old ->
            val songs = if (read.complete) read.songs else (read.songs + old.songs).distinctBy { it.key }
            old.copy(
                title = read.title,
                subtitle = read.subtitle,
                cover = read.cover ?: old.cover,
                songs = songs,
                without = old.without.intersect(songs.mapTo(HashSet()) { it.key }),
                syncedAtMs = nowMs(),
                gone = false,
            )
        }
        sweep()
    }

    private suspend fun change(key: SourceKey, edit: (KeptList) -> KeptList) =
        lists.edit { old -> old.map { if (it.key == key) edit(it) else it } }

    /** Asked again for every few songs, so [versions] remembers the hashes it has made. */
    private fun missing(versions: MutableMap<String, String>): List<SourceSong> = wanted().filter { song ->
        val here = songs.find(song.key) ?: return@filter true
        here.version != versions.getOrPut(song.version()) { KeptFiles.hash(song.version()) }
    }

    private fun missingCovers(): List<SourceKey> = wantedCovers().filter { covers.find(it) == null }

    private fun wanted(): List<SourceSong> = lists.all.value.flatMap { it.wanted }.distinctBy { it.key }

    private fun wantedCovers(): List<SourceKey> =
        lists.all.value.flatMap { list -> list.wanted.map { it.cover } + list.cover }.filterNotNull().distinct()

    private suspend fun fetch(song: SourceSong) {
        val target = songs.place(song.key, song.version(), song.file.extension)
        fetcher.fetch(source(song.key).stream(song.key, StreamQuality.Original), target)
        songs.added(target)
        // The user may have removed it while it was on its way.
        if (!isKept(song.key)) sweep()
    }

    private suspend fun fetchCover(cover: SourceKey) {
        val target = covers.place(cover, "", null)
        fetcher.fetch(source(cover).cover(cover, COVER_PX), target)
        covers.added(target)
    }

    private fun sweep() {
        if (!lists.areAllKnown) return
        songs.keepOnly(wanted().mapTo(HashSet()) { songs.nameOf(it.key) })
        covers.keepOnly(wantedCovers().mapTo(HashSet(), covers::nameOf))
    }

    private suspend fun source(key: SourceKey) =
        sourceOf(key) ?: throw SourceException(Problem.Login, "This source needs you to sign in again")

    private fun progress(list: KeptList): KeptProgress {
        val there = list.wanted.mapNotNull { songs.find(it.key) }
        return KeptProgress(list, there.size, list.wanted.size, there.sumOf { it.bytes })
    }

    /** Another one means the file at the source was replaced. */
    private fun SourceSong.version(): String = (file.sizeBytes ?: durationMs ?: 0).toString()

    private companion object {
        val FOLDERS = setOf(SourceKind.WebDav, SourceKind.Smb)
        const val AT_ONCE = 2
        const val COVER_PX = 640
        const val REFRESH_MS = 3 * 60 * 60_000L
        const val RETRY_MS = 15 * 60_000L
    }
}
