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

import fork.analysis.apple.AppleLookup
import fork.analysis.apple.AppleSong
import fork.automix.best.BestMix
import fork.automix.best.SongSummary
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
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

        fun log(line: String)
    }

    private val apple by lazy { AppleLookup(client) }
    private val models = ModelFiles(File(kept, "models"), client)
    private val kicks = KickTracks(File(kept, "kicks"), app::log)
    private var wanted = emptyList<String>()

    /** How many songs to have ready, with the one playing. More once Best Mix was asked for. */
    @Volatile
    var ahead = NEXT
        private set

    private val queue =
        SongQueue(
            store = AnalysisStore(File(kept, "songs")),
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
        )

    init {
        ForkV2Automix.kickLock = { from, to, plan, _ -> kicks.lock(from, to, plan) }
    }

    /** The songs to have ready, nearest first. Does nothing while they stay the same, so ask as often as you like. */
    fun want(ids: List<String>) {
        if (ids == wanted) return
        wanted = ids
        queue.want(ids)
    }

    /** Goes up with every finished analysis. */
    val changes: StateFlow<Int> get() = queue.changes

    suspend fun get(id: String): ForkV2Analysis? = withContext(Dispatchers.IO) { queue.get(id) }

    /** Best Mix: where each of [ids] should go after [before]; null while too few are analysed, and more are then made ready. */
    suspend fun order(before: String?, ids: List<String>): List<Int>? {
        ahead = FOR_BEST_MIX
        val known = (listOfNotNull(before) + ids.take(BestMix.MOST_SONGS)).distinct().mapNotNull { id -> get(id)?.let { id to it } }.toMap()
        fun song(id: String) = BestMix.Song(id, known[id]?.let(SongSummary::of), id in known)
        return withContext(Dispatchers.Default) {
            BestMix.sort(ids.map(::song), before?.let(::song)) { a, b -> BestMix.planCost(a, b, known.getValue(a), known.getValue(b)) }?.also {
                app.log("Best Mix: ${it.sorted} of ${ids.size} songs sorted, ${it.planned} pairs planned, ${it.onTheBeat} on the beat")
            }?.order
        }
    }

    private companion object {
        const val NEXT = 3
        const val FOR_BEST_MIX = 12
    }
}
