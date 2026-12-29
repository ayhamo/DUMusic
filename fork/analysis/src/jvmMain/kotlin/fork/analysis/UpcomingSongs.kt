/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.MixOrder
import com.maxrave.domain.fork.MusicEnd
import com.maxrave.domain.fork.TransitionStudio
import com.maxrave.domain.fork.WholeQueue
import fork.analysis.apple.AppleLookup
import fork.analysis.apple.AppleSong
import fork.automix.best.BestMix
import fork.automix.best.SongSummary
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2EditorGeometry
import fork.automix.plan.ForkV2OverrideStore
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.simpmusic.fork.addons.Song

/** The analyses of the songs that play next, the same on the phone and the PC. */
class UpcomingSongs(kept: File, temporary: File, client: OkHttpClient, private val app: App) {
    /** What the phone and the PC do in their own way. */
    interface App {
        suspend fun decode(id: String, into: File): PcmFile?

        /** The names Apple Music is searched by; null: not to be asked. */
        suspend fun aboutForApple(id: String, durationSec: Double): Song?

        /** The playing song, the ones after it and the rest of its playlist, each once. */
        suspend fun wholeQueue(): List<String>

        /** Whether a mix is playing. */
        val mixing: Flow<Boolean>

        fun log(line: String)
    }

    private val apple by lazy { AppleLookup(client) }
    private val models = ModelFiles(File(kept, "models"))
    private val kicks = KickTracks(File(kept, "kicks"), app::log)
    private var wanted = emptyList<String>()

    /** How many songs to have ready, with the one playing. More once Best Mix was asked for. */
    @Volatile
    var ahead = NEXT
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var reading: Job? = null

    private val store = AnalysisStore(File(kept, "songs"))
    private val watch =
        AnalysisWatch(BandStore(File(kept, "bands"), app::log), store::isGood, WholeQueue.MOST_SONGS, ::analyseAll)

    private val queue =
        SongQueue(
            store = store,
            models = models,
            source =
                object : SongSource {
                    override suspend fun decode(id: String, into: File) = app.decode(id, into)

                    override suspend fun apple(id: String, durationSec: Double): AppleSong? =
                        app.aboutForApple(id, durationSec)?.let { apple.find(it, app::log) }
                },
            temporary = temporary,
            log = app::log,
            kicks = kicks,
            watch = watch,
            withBands = { TransitionStudio.detailed },
            mixing = { app.mixing },
        )

    init {
        watch.again = queue::again
        AnalysisWatch.current.value = watch
        ForkV2Automix.musicEnd = MusicEnd::of
        ForkV2Automix.mixedLater = { MusicEnd.mixedLater = it }
        ForkV2Automix.kickLock = { from, to, plan, _ -> kicks.lock(from, to, plan) }
    }

    /** The songs to have ready, nearest first. Does nothing while they stay the same, so ask as often as you like. */
    fun want(ids: List<String>) {
        if (ids == wanted) return
        wanted = ids
        queue.want(ids)
    }

    /** Called by [watch], one call after the other. */
    private fun analyseAll(on: Boolean) {
        reading?.cancel()
        reading = null
        if (on) reading = scope.launch { watch.read(wholeQueue(), queue::analyseAll) } else queue.analyseAll(emptyList())
    }

    private suspend fun wholeQueue(): List<String> =
        try {
            app.wholeQueue()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            app.log("the queue can't be read: $e")
            emptyList()
        }

    /** Goes up with every finished analysis. */
    val changes: StateFlow<Int> get() = queue.changes

    suspend fun get(id: String): ForkV2Analysis? = withContext(Dispatchers.IO) { queue.get(id) }

    /** The tempo beats are counted at where [id] ends; null while it isn't analysed. */
    fun tempoAtEnd(id: String): Double? = ForkV2EditorGeometry.editorGrid(queue.get(id), true)?.bpm

    /** Best Mix: the best order of [ids] after [before]; null while too few are analysed, and more are then made ready. */
    suspend fun order(before: String?, ids: List<String>): MixOrder? {
        ahead = FOR_BEST_MIX
        val known = (listOfNotNull(before) + ids.take(BestMix.MOST_SONGS)).distinct().mapNotNull { id -> get(id)?.let { id to it } }.toMap()
        fun song(id: String) = BestMix.Song(id, known[id]?.let(SongSummary::of), id in known)
        return withContext(Dispatchers.Default) {
            BestMix.sort(
                ids.map(::song),
                before?.let(::song),
                plan = { a, b -> BestMix.planCost(a, b, known.getValue(a), known.getValue(b)) },
                saved = { a, b -> ForkV2OverrideStore.get(a, b)?.isMix() == true },
            )?.also {
                app.log("Best Mix: ${it.sorted} of ${ids.size} songs sorted, ${it.saved} saved mixes, ${it.planned} pairs planned, ${it.onTheBeat} on the beat")
            }?.let { MixOrder(it.order, it.sorted, it.planned, it.onTheBeat, it.saved) }
        }
    }

    private companion object {
        const val NEXT = 3
        const val FOR_BEST_MIX = 12
    }
}
