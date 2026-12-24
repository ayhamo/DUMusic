/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.analysis.apple.AppleSong
import fork.automix.plan.ForkV2Analysis
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The song is longer than [SongAnalyzer.LONGEST_SEC]: never to be asked for again. */
class SongTooLong : Exception("too long")

/** What the queue needs from the app it runs in. */
interface SongSource {
    /** Decodes a song whole into [into], or null when it can't be had now. Must not disturb what is playing. May throw [SongTooLong] before that. */
    suspend fun decode(id: String, into: File): PcmFile?

    /** The same song on Apple Music, or null: not there, not allowed, not reachable. */
    suspend fun apple(id: String, durationSec: Double): AppleSong?
}

/**
 * Analyses the songs that play next, one at a time on one slow thread, nearest first. What is no longer coming up is
 * dropped at once, also in the middle.
 */
class SongQueue(
    private val store: AnalysisStore,
    private val models: ModelFiles,
    private val source: SongSource,
    private val temporary: File,
    private val log: (String) -> Unit,
    private val retryMs: Long = RETRY_MS,
    private val kicks: KickTracks? = null,
) {
    private val worker =
        Executors.newSingleThreadExecutor { Thread(it, "song-analysis").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } }
            .asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + worker)
    private var wanted = emptyList<String>()
    private var running: Pair<String, Job>? = null
    private val failures = HashMap<String, Failure>()
    private var noModels: Failure? = null // held against no song
    private val calls = Channel<Unit>(Channel.CONFLATED)
    private val finished = MutableStateFlow(0)

    private class Failure(val times: Int, val at: Long, val forGood: Boolean = false)

    /** Goes up with every new analysis, so that a plan made without it can be made again. */
    val changes: StateFlow<Int> = finished

    init {
        // left behind when the app was closed in the middle
        temporary.listFiles()?.forEach { it.deleteRecursively() }
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            while (true) {
                while (true) (start() ?: break).join()
                val wait = nextTry()
                if (wait == null) calls.receive() else withTimeoutOrNull(wait) { calls.receive() }
            }
        }
    }

    fun get(id: String): ForkV2Analysis? = store.get(id)

    /** The songs to have ready, nearest first. Cheap: call it as often as the queue changes. */
    @Synchronized
    fun want(ids: List<String>) {
        wanted = ids
        running?.let { (id, job) -> if (id !in ids) job.cancel() }
        calls.trySend(Unit)
    }

    /** The saved analyses are read without the lock: the player's thread needs it in [want]. */
    private fun start(): Job? {
        while (true) {
            val id = ready().firstOrNull { store.get(it) == null } ?: return null
            begin(id)?.let { return it }
        }
    }

    @Synchronized
    private fun ready(): List<String> {
        running = null
        return if (modelsWait() > 0) emptyList() else wanted.filter { it.isNotBlank() && !heldBack(it) }
    }

    /** Null when the song is no longer wanted. */
    @Synchronized
    private fun begin(id: String): Job? = if (id in wanted) scope.launch { analyse(id) }.also { running = id to it } else null

    private fun heldBack(id: String): Boolean {
        val f = failures[id] ?: return false
        return f.forGood || songWait(f) > 0
    }

    /** The first tries come soon, for a lost connection; then an hour later, and each time after twice that, up to eight. */
    private fun songWait(f: Failure): Long = left(f, if (f.times < TRIES) retryMs else retryMs * LONGER shl minOf(f.times - TRIES, MOST_LONGER_DOUBLED))

    /** Without room the models fail for every song; each time they are left alone for twice as long. */
    private fun modelsWait(): Long = noModels?.let { left(it, retryMs shl minOf(it.times - 1, MOST_DOUBLED)) } ?: 0L

    private fun left(f: Failure, wait: Long) = (f.at + wait - System.currentTimeMillis()).coerceAtMost(wait)

    /** Milliseconds until a wanted song that failed may be tried again, or null when none is waiting. */
    private fun nextTry(): Long? = waits().filter { (id, _) -> store.get(id) == null }.minOfOrNull { (_, wait) -> wait }

    @Synchronized
    private fun waits(): List<Pair<String, Long>> {
        val models = modelsWait()
        return wanted
            .filter { it.isNotBlank() && failures[it]?.forGood != true }
            .map { id -> id to maxOf(models, failures[id]?.let(::songWait) ?: 0L, 1L) }
    }

    private suspend fun analyse(id: String) {
        val started = System.currentTimeMillis()
        try {
            if (!modelsReady()) return
            temporary.mkdirs()
            val pcm = source.decode(id, File(temporary, "song.pcm")) ?: return failed(id, "can't be decoded")
            pcm.use { song ->
                if (song.seconds > SongAnalyzer.LONGEST_SEC) return failed(id, "too long", forGood = true)
                val decoded = System.currentTimeMillis()
                val apple = source.apple(id, song.seconds)
                val job = currentCoroutineContext()
                val a = models.open().use { SongAnalyzer(it.beats, it.vocals).analyse(id, song, apple, { why -> log("$id: $why") }) { job.ensureActive() } }
                kicks?.keep(id, song) { job.ensureActive() }
                store.put(id, a)
                finished.value++
                log(
                    "$id analysed: %.2f BPM (%.2f), end %.2f BPM (%.2f), %s, decoded in %d ms, measured in %d ms".format(
                        a.bpm, a.gridConfidence, a.tailGrid?.bpm ?: 0.0, a.tailGrid?.gridConfidence ?: 0.0, a.keyName,
                        decoded - started, System.currentTimeMillis() - decoded,
                    ),
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SongTooLong) {
            failed(id, "too long", forGood = true)
        } catch (e: Throwable) {
            // also a missing native library or too little memory: the song then plays unanalysed
            failed(id, e.toString())
        }
    }

    @Synchronized
    private fun modelsTried(why: IOException?) {
        noModels = if (why == null) null else Failure((noModels?.times ?: 0) + 1, System.currentTimeMillis())
        if (why != null) log("no models: $why")
    }

    private fun modelsReady(): Boolean {
        val why = try { models.ensure(); null } catch (e: IOException) { e }
        modelsTried(why)
        return why == null
    }

    @Synchronized
    private fun failed(id: String, why: String, forGood: Boolean = false) {
        failures[id] = Failure((failures[id]?.times ?: 0) + 1, System.currentTimeMillis(), forGood)
        log("$id not analysed: $why")
    }

    private companion object {
        const val TRIES = 3
        const val RETRY_MS = 60_000L
        const val MOST_DOUBLED = 4
        const val LONGER = 60
        const val MOST_LONGER_DOUBLED = 3
    }
}
