/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.AnalysisProgress.Stage
import fork.analysis.apple.AppleSong
import fork.automix.plan.ForkV2Analysis
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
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
 * dropped at once, also in the middle. [analyseAll] adds the whole queue, whose songs wait for those and for mixes,
 * also in the middle.
 */
class SongQueue(
    private val store: AnalysisStore,
    private val models: ModelFiles,
    private val source: SongSource,
    private val temporary: File,
    private val log: (String) -> Unit,
    private val retryMs: Long = RETRY_MS,
    private val kicks: KickTracks? = null,
    private val watch: AnalysisWatch? = null,
    /** Whether the songs' bands are shown anywhere. */
    private val withBands: () -> Boolean = { false },
    /** Whether a mix is playing. */
    private val mixing: () -> Flow<Boolean> = { flowOf(false) },
    private val restMs: Long = REST_MS,
    private val downloadMs: Long = DOWNLOAD_MS,
    private val analysisMs: Long = ANALYSIS_MS,
) {
    private val worker =
        Executors.newSingleThreadExecutor { Thread(it, "song-analysis").apply { isDaemon = true; priority = Thread.MIN_PRIORITY + 1 } }
            .asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + worker)
    private val besideIt = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var wanted = emptyList<String>()
    private var running: Running? = null
    private val failures = HashMap<String, Failure>()
    private var noModels: Failure? = null // held against no song
    private val calls = Channel<Unit>(Channel.CONFLATED)
    private val finished = MutableStateFlow(0)

    /** The songs of the whole queue that are still to be tried, each once. */
    private val whole = ArrayDeque<String>()
    private var followsMixes: Job? = null
    private var mixIsPlaying = false
    private var restsUntil = 0L

    /** The song of the whole queue that is loaded, or being loaded, and stays so while others go before it. */
    private var kept: Kept? = null
    private var keptFiles = 0

    /** Whether the running song of the whole queue only waits for a mix to end. */
    private var waitsForMix = false

    /** Goes up when the analysis of the whole queue begins or is stopped. */
    private var round = 0

    /** The songs of the whole queue whose kicks and bands are kept. */
    private val besides = HashSet<String>()

    /** [round]: that of the whole queue it belongs to, or null. */
    private class Running(val id: String, val job: Job, val round: Int? = null)

    private class Kept(val id: String, val pcm: Deferred<PcmFile?>)

    private class Failure(val times: Int, val at: Long, val forGood: Boolean = false)

    /** Goes up with every new analysis, so that a plan made without it can be made again. */
    val changes: StateFlow<Int> = finished

    init {
        // left behind when the app was closed in the middle
        temporary.listFiles()?.forEach { it.deleteRecursively() }
        besideIt.launch {
            while (true) {
                while (true) follow(start() ?: startWhole() ?: break)
                val wait = nextTry()
                if (wait == null) calls.receive() else withTimeoutOrNull(wait) { calls.receive() }
            }
        }
    }

    fun get(id: String): ForkV2Analysis? = store.get(id)

    /** The songs to have ready, nearest first. Cheap: call it as often as the queue changes. */
    fun want(ids: List<String>) {
        take(ids)
        watch?.want(ids)
    }

    @Synchronized
    private fun take(ids: List<String>) {
        wanted = ids
        running?.let { if (it.round == null && it.id !in ids && it.id !in whole) it.job.cancel() }
        calls.trySend(Unit)
    }

    /** Looks again for what is missing. */
    fun again() {
        calls.trySend(Unit)
    }

    /** Analyses [ids] too, each tried once, also one that failed before. None: stops after the song that is being analysed. */
    @Synchronized
    fun analyseAll(ids: List<String>) {
        round++
        whole.clear()
        whole.addAll(ids)
        if (kept?.id != running?.id) forget()
        followsMixes?.cancel()
        followsMixes = null
        if (ids.isNotEmpty()) {
            besides.clear()
            mixIsPlaying = true // until it is known
            followsMixes = besideIt.launch { mixing().collect { mix(it) } }
        }
        calls.trySend(Unit)
    }

    private fun mix(playing: Boolean) {
        synchronized(this) { mixIsPlaying = playing }
        watch?.waits(playing)
        calls.trySend(Unit)
    }

    /** Until [job] is over; a wanted song may end it before that. */
    private suspend fun follow(job: Job) {
        while (job.isActive) {
            giveWay()
            select {
                job.onJoin {}
                calls.onReceive {}
            }
        }
        job.join()
    }

    /** Ends the song that only the whole queue needs when another is wanted. Its turn comes again, and what is loaded of it stays. */
    private fun giveWay() {
        val now = inTheWay() ?: return
        val next = due().firstOrNull { !store.isGood(it) } ?: return
        giveWay(now, next)
    }

    /** The running song, if a wanted one needn't wait for it. One that is wanted itself doesn't wait for a mix either. */
    @Synchronized
    private fun inTheWay(): Running? = running?.takeIf { it.id !in wanted || (it.round != null && waitsForMix) }

    @Synchronized
    private fun giveWay(now: Running, next: String) {
        if (inTheWay() !== now || next !in wanted) return
        if (now.round == round && now.id !in whole) whole.addFirst(now.id)
        now.job.cancel()
    }

    /** The saved analyses are read without the lock: the player's thread needs it in [want]. */
    private fun start(): Job? {
        while (true) {
            val ready = ready()
            val id = ready.firstOrNull { !store.isGood(it) } ?: ready.take(WITH_BANDS).firstOrNull(::lacksBands) ?: return null
            begin(id)?.let { return it }
        }
    }

    /** The next song of the whole queue, unless a mix is playing or the last download was only just. */
    private fun startWhole(): Job? {
        while (true) {
            val id = nextOfWhole() ?: return null
            when {
                watch?.isDone(id) == true -> skip(id)
                store.isGood(id) -> skip(id).also { watch?.wasGood(id) }
                isTooLong(id) -> skip(id).also { watch?.at(id, Stage.TOO_LONG, "too long") }
                else -> beginWhole(id)?.let { return it }
            }
        }
    }

    @Synchronized
    private fun nextOfWhole(): String? = if (mixIsPlaying || restsUntil > System.currentTimeMillis()) null else whole.firstOrNull()

    @Synchronized
    private fun skip(id: String) {
        if (whole.firstOrNull() == id) whole.removeFirst()
    }

    @Synchronized
    private fun isTooLong(id: String) = failures[id]?.forGood == true

    /** Null when it was stopped meanwhile. */
    @Synchronized
    private fun beginWhole(id: String): Job? {
        if (whole.firstOrNull() != id) return null
        whole.removeFirst()
        waitsForMix = false
        return scope.launch { analyse(id, ofWhole = true) }.also { running = Running(id, it, round) }
    }

    @Synchronized
    private fun ready(): List<String> {
        running = null
        kept?.let { if (it.id !in whole) forget() }
        return due()
    }

    @Synchronized
    private fun due(): List<String> = if (modelsWait() > 0) emptyList() else wanted.filter { it.isNotBlank() && !heldBack(it) }

    /** Null when the song is no longer wanted. */
    @Synchronized
    private fun begin(id: String): Job? = if (id in wanted) scope.launch { if (!store.isGood(id)) analyse(id) else onlyBands(id) }.also { running = Running(id, it) } else null

    /** Songs analysed before there was anywhere to see their bands. */
    private fun lacksBands(id: String) = withBands() && watch?.bands?.missing(id) == true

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
    private fun nextTry(): Long? = listOfNotNull(waits().filter { (id, _) -> !store.isGood(id) }.minOfOrNull { (_, wait) -> wait }, restOfWhole()).minOrNull()

    /** Null also while a mix is playing: its end is told. */
    @Synchronized
    private fun restOfWhole(): Long? = if (whole.isEmpty() || mixIsPlaying) null else (restsUntil - System.currentTimeMillis()).coerceIn(1L, maxOf(restMs, 1L))

    @Synchronized
    private fun waits(): List<Pair<String, Long>> {
        val models = modelsWait()
        return wanted
            .filter { it.isNotBlank() && failures[it]?.forGood != true }
            .map { id -> id to maxOf(models, failures[id]?.let(::songWait) ?: 0L, 1L) }
    }

    /** A song of the whole queue may only take so long, or one could hold up all the others. */
    private suspend fun <T : Any> within(limitMs: Long, ofWhole: Boolean, what: suspend () -> T?): T? = if (ofWhole) withTimeoutOrNull(limitMs) { what() } else what()

    /** A song of the whole queue goes on loading when another goes before it, or it would begin anew each time. */
    private suspend fun load(id: String, ofWhole: Boolean): PcmFile? {
        val loading = keptFor(id, ofWhole) ?: return source.decode(id, File(temporary, "song.pcm"))
        return loading.pcm.await()
    }

    @Synchronized
    private fun keptFor(id: String, ofWhole: Boolean): Kept? {
        kept?.let { if (it.id == id) return it }
        if (!ofWhole) return null
        forget()
        // a name of its own: the one before may still be let go of
        val file = File(temporary, "whole-${keptFiles++}.pcm")
        val pcm = besideIt.async { withTimeoutOrNull(downloadMs) { source.decode(id, file) }.also { rest() } }
        return Kept(id, pcm).also { kept = it }
    }

    /** Whether [id] only gave way to another song and stays loaded. */
    @Synchronized
    private fun staysLoaded(id: String, isOver: Boolean): Boolean {
        if (kept?.id != id) return false
        if (!isOver && id in whole) return true
        forget()
        return false
    }

    @Synchronized
    private fun forget() {
        val pcm = kept?.pcm ?: return
        kept = null
        pcm.cancel()
        besideIt.launch { runCatching { pcm.await()?.close() } }
    }

    @Synchronized
    private fun waitsForMix(on: Boolean) {
        waitsForMix = on
        if (on) calls.trySend(Unit) // a song that came to be wanted before
    }

    private suspend fun analyse(id: String, ofWhole: Boolean = false) {
        val started = System.currentTimeMillis()
        var pcm: PcmFile? = null
        try {
            if (!modelsReady()) {
                if (ofWhole) giveUp()
                return
            }
            watch?.at(id, Stage.LOADING)
            temporary.mkdirs()
            val song = load(id, ofWhole) ?: return failed(id, "can't be decoded")
            pcm = song
            if (song.seconds > SongAnalyzer.LONGEST_SEC) return failed(id, "too long", forGood = true)
            val decoded = System.currentTimeMillis()
            if (ofWhole) {
                waitsForMix(true)
                mixing().first { !it }
                waitsForMix(false)
            }
            watch?.at(id, Stage.MEASURING)
            val a = within(analysisMs, ofWhole) { measure(id, song, !ofWhole || isBeside(id)) } ?: return failed(id, "takes too long to analyse")
            store.put(id, a)
            watch?.analysed(id)
            finished.value++
            log(
                "$id analysed: %.2f BPM (%.2f), end %.2f BPM (%.2f), %s, decoded in %d ms, measured in %d ms".format(
                    a.bpm, a.gridConfidence, a.tailGrid?.bpm ?: 0.0, a.tailGrid?.gridConfidence ?: 0.0, a.keyName,
                    decoded - started, System.currentTimeMillis() - decoded,
                ),
            )
        } catch (e: CancellationException) {
            watch?.over(id)
            throw e
        } catch (e: SongTooLong) {
            failed(id, "too long", forGood = true)
        } catch (e: Throwable) {
            // also a missing native library or too little memory: the song then plays unanalysed
            failed(id, e.toString())
        } finally {
            if (!staysLoaded(id, isOver = currentCoroutineContext().isActive)) pcm?.close()
        }
    }

    private suspend fun measure(id: String, song: PcmFile, beside: Boolean): ForkV2Analysis {
        // another recording may play under this id by now
        val before = store.withOldSinging(id)?.takeIf { abs(it.durationSec - song.seconds) < SAME_SEC }
        val apple = if (before == null) source.apple(id, song.seconds) else null
        val job = currentCoroutineContext()
        val a =
            models.open().use {
                val analyzer = SongAnalyzer(it.beats, it.vocals)
                if (before != null) {
                    watch?.at(id, Stage.FINDING)
                    log("$id: only the singing is looked for again")
                    analyzer.singAgain(before, song) { job.ensureActive() }
                } else {
                    analyzer.analyse(id, song, apple, { why -> log("$id: $why") }, { watch?.at(id, Stage.FINDING) }) { job.ensureActive() }
                }
            }
        if (beside) kicks?.keep(id, song) { job.ensureActive() }
        watch?.at(id, Stage.SAVING)
        if (beside) watch?.bands?.keep(id, song) { job.ensureActive() }
        return a
    }

    /** There is room for the kicks and bands of some hundred songs: those that come first in the queue. */
    @Synchronized
    private fun isBeside(id: String) = id in besides || (besides.size < MOST_BESIDES && besides.add(id))

    @Synchronized
    private fun rest() {
        restsUntil = System.currentTimeMillis() + restMs
    }

    /** The models can't be had, so no song can be analysed. */
    private fun giveUp() {
        analyseAll(emptyList())
        watch?.giveUp()
    }

    private suspend fun onlyBands(id: String) {
        val bands = watch?.bands ?: return
        try {
            temporary.mkdirs()
            val pcm = source.decode(id, File(temporary, "song.pcm")) ?: return bands.gaveUp(id, "can't be decoded")
            val job = currentCoroutineContext()
            pcm.use { bands.keep(id, it) { job.ensureActive() } }
            watch.over(id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            bands.gaveUp(id, e.toString())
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
        if (why != null) wantedNow().forEach { if (!store.isGood(it)) watch?.at(it, Stage.FAILED, why.message ?: why.toString()) }
        return why == null
    }

    @Synchronized
    private fun wantedNow() = wanted

    private fun failed(id: String, why: String, forGood: Boolean = false) {
        remember(id, forGood)
        watch?.at(id, if (forGood) Stage.TOO_LONG else Stage.FAILED, why)
        log("$id not analysed: $why")
    }

    @Synchronized
    private fun remember(id: String, forGood: Boolean) {
        failures[id] = Failure((failures[id]?.times ?: 0) + 1, System.currentTimeMillis(), forGood)
    }

    private companion object {
        /** So many of the next songs are decoded again for their bands alone. */
        const val WITH_BANDS = 3
        const val TRIES = 3
        const val RETRY_MS = 60_000L
        const val MOST_DOUBLED = 4
        const val LONGER = 60
        const val MOST_LONGER_DOUBLED = 3
        const val REST_MS = 2_000L
        const val DOWNLOAD_MS = 120_000L
        const val ANALYSIS_MS = 300_000L
        const val MOST_BESIDES = 250
        const val SAME_SEC = 0.05
    }
}
