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
package fork.analysis

import fork.analysis.apple.AppleSong
import fork.automix.plan.ForkV2Analysis
import java.io.File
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
    private val current = MutableStateFlow<String?>(null)

    private class Failure(val times: Int, val at: Long)

    /** Goes up with every new analysis, so that a plan made without it can be made again. */
    val changes: StateFlow<Int> = finished

    /** The song being analysed. */
    val analysing: StateFlow<String?> = current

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

    @Synchronized
    private fun start(): Job? {
        running = null
        if (modelsWait() > 0) return null
        val id = wanted.firstOrNull { it.isNotBlank() && !heldBack(it) && store.get(it) == null } ?: return null
        return scope.launch { analyse(id) }.also { running = id to it }
    }

    private fun heldBack(id: String): Boolean {
        val f = failures[id] ?: return false
        return f.times >= TRIES || left(f, retryMs) > 0
    }

    /** Without a connection or room the models fail for every song; each time they are left alone for twice as long. */
    private fun modelsWait(): Long = noModels?.let { left(it, retryMs shl minOf(it.times - 1, MOST_DOUBLED)) } ?: 0L

    private fun left(f: Failure, wait: Long) = (f.at + wait - System.currentTimeMillis()).coerceAtMost(wait)

    /** Milliseconds until a wanted song that failed may be tried again, or null when none is waiting. */
    @Synchronized
    private fun nextTry(): Long? {
        val models = modelsWait()
        return wanted
            .filter { it.isNotBlank() && (failures[it]?.times ?: 0) < TRIES && store.get(it) == null }
            .minOfOrNull { id -> maxOf(models, failures[id]?.let { left(it, retryMs) } ?: 0L, 1L) }
    }

    private suspend fun analyse(id: String) {
        val started = System.currentTimeMillis()
        current.value = id
        try {
            val ready = models.ensure()
            modelsTried(ready)
            if (!ready) return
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
        } finally {
            current.value = null
        }
    }

    @Synchronized
    private fun modelsTried(ready: Boolean) {
        noModels = if (ready) null else Failure((noModels?.times ?: 0) + 1, System.currentTimeMillis())
        if (!ready) log("no models: ${models.state.value}")
    }

    @Synchronized
    private fun failed(id: String, why: String, forGood: Boolean = false) {
        failures[id] = Failure(if (forGood) TRIES else (failures[id]?.times ?: 0) + 1, System.currentTimeMillis())
        log("$id not analysed: $why")
    }

    private companion object {
        const val TRIES = 3
        const val RETRY_MS = 60_000L
        const val MOST_DOUBLED = 4
    }
}
