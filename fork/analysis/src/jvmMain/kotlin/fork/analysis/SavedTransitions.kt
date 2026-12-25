/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import com.maxrave.domain.fork.TransitionStudio
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2Cues
import fork.automix.plan.ForkV2EditorGeometry
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Transition
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The transition overview and editor on top of the planner; what is changed goes to [ForkV2OverrideStore], where the players read it. */
class SavedTransitions(scope: CoroutineScope, analysed: StateFlow<Int>, private val temporary: File, private val app: App) : TransitionStudio {
    /** What the phone and the PC do in their own way. */
    interface App {
        suspend fun analysis(id: String): ForkV2Analysis?

        suspend fun decode(id: String, into: File): PcmFile?

        /** Plays [file] from [startSec] to [endSec] and says where it is; returns at the end, stops when cancelled. */
        suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit)
    }

    private class Look(val from: ForkV2Analysis, val to: ForkV2Analysis, val planned: ForkV2Transition, val saved: ForkV2MixOverride?)

    override val changes = combine(analysed, ForkV2OverrideStore.changes) { a, b -> a + b }.stateIn(scope, SharingStarted.Eagerly, 0)

    override suspend fun look(pair: SongPair, positionSec: Double): TransitionPicture? =
        withContext(Dispatchers.Default) { plan(pair, positionSec)?.let { TransitionPainter(it.planned, it.from, it.to).paint(it.saved) } }

    private suspend fun plan(pair: SongPair, positionSec: Double): Look? {
        val from = app.analysis(pair.from) ?: return null
        val to = app.analysis(pair.to) ?: return null
        val saved = ForkV2OverrideStore.get(pair.from, pair.to)
        val planned =
            try {
                ForkV2Automix.planShown(pair.from, pair.to, from, to, from.durationSec, positionSec, saved)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                return null // nothing to show, rather than an app that closes
            }
        return Look(from, to, planned, saved)
    }

    /** One edit after the other: each starts from what the one before saved. */
    private val edits = Mutex()

    override suspend fun change(pair: SongPair, change: TransitionChange) = edits.withLock { changed(pair, change) }

    override suspend fun move(pair: SongPair, positionSec: Double, outgoing: Boolean, bySec: Double, exact: Boolean): Boolean =
        edits.withLock { moved(pair, positionSec, outgoing, bySec, exact) }

    private suspend fun changed(pair: SongPair, change: TransitionChange) =
        withContext(Dispatchers.IO) {
            val saved = ForkV2OverrideStore.get(pair.from, pair.to)
            val unlocking = change is TransitionChange.Lock || change == TransitionChange.Reset
            if (saved?.lock == true && !unlocking) return@withContext
            when (change) {
                is TransitionChange.Preset -> {
                    val shown = if (change.name == "custom") shown(pair, saved) else null
                    save(pair, saved, ForkV2Cues.Edit(preset = true), shown) { preset = change.name.takeIf { it != "auto" }; if (change.name == "custom") lanes(saved, shown) }
                }
                is TransitionChange.Bars -> save(pair, saved, ForkV2Cues.Edit(bars = true)) { bars = change.bars }
                is TransitionChange.BeatMatch -> save(pair, saved, ForkV2Cues.Edit(beatMatch = true)) { beatMatch = change.name.takeIf { it != "auto" } }
                is TransitionChange.Shape -> {
                    val shown = shown(pair, saved)
                    save(pair, saved, ForkV2Cues.Edit(preset = true), shown) {
                        preset = "custom"
                        lanes(saved, shown)
                        setLane(change.lane, change.name)
                    }
                }
                is TransitionChange.Lock -> ForkV2OverrideStore.setLocked(pair.from, pair.to, change.on)
                TransitionChange.Reset -> ForkV2OverrideStore.reset(pair.from, pair.to)
            }
            Unit
        }

    /** The mix for [pair] as it plays, which the first change of its curves starts from; null once [saved] has its own. */
    private suspend fun shown(pair: SongPair, saved: ForkV2MixOverride?): Look? = if (saved?.preset == "custom") null else plan(pair, 0.0)

    /** The curves [saved] has now, or those of the build-up in [shown], as the custom ones to start from; drawn ones stay as they are. */
    private fun ForkV2MixOverride.lanes(saved: ForkV2MixOverride?, shown: Look?) {
        if (saved?.preset == "custom") return
        if (shown != null && (saved?.presetOrAuto() ?: "auto") == "auto" && ForkV2Cues.fresh(saved, shown.planned.plan)) return ForkV2Cues.autoLanes(this, shown.planned.plan, ForkV2EditorGeometry.editorGrid(shown.from, true))
        val now = ForkV2EditorGeometry.lanesNow(saved)
        ForkV2MixOverride.LANES.forEachIndexed { k, lane -> setLane(lane, now[k]) }
    }

    private fun save(pair: SongPair, saved: ForkV2MixOverride?, edit: ForkV2Cues.Edit, shown: Look? = null, change: ForkV2MixOverride.() -> Unit) {
        val edited =
            ForkV2EditorGeometry.edited(saved, edit.preset) {
                change()
                val (outGrid, inGrid) = ForkV2EditorGeometry.editorGrid(shown?.from, true) to ForkV2EditorGeometry.editorGrid(shown?.to, false)
                ForkV2Cues.edited(saved, this, edit, shown?.planned?.plan, outGrid, inGrid)
            }
        if (edited == null) ForkV2OverrideStore.reset(pair.from, pair.to) else ForkV2OverrideStore.put(pair.from, pair.to, edited)
    }

    private suspend fun moved(pair: SongPair, positionSec: Double, outgoing: Boolean, bySec: Double, exact: Boolean): Boolean =
        withContext(Dispatchers.Default) {
            // planned from the song's start: near its end the playhead pushes the mix-out along, and that place would be saved
            val now = plan(pair, 0.0) ?: return@withContext false
            val plan = now.planned.plan
            if (now.saved?.lock == true || plan.style == "loop") return@withContext false
            val playing = now.from
            val limits = ForkV2EditorGeometry.windowLimits(plan, playing, now.to, ForkV2EditorGeometry.earliestMove(plan, positionSec))
            val outGrid = ForkV2EditorGeometry.editorGrid(playing, true)
            val inGrid = ForkV2EditorGeometry.editorGrid(now.to, false)
            val base = if (outgoing) plan.mixOutTrackTime else plan.mixInTrackTime
            val snap = !exact && now.saved?.beatMatch != "off"
            val to =
                ForkV2EditorGeometry.dragTo(
                    base + bySec, limits.lo(outgoing), limits.hi(outgoing), if (outgoing) outGrid else inGrid, snap, beats = false, out = outgoing,
                )
            val window = ForkV2EditorGeometry.windowWith(now.saved, outgoing, to.pos, plan.mixOutTrackTime, plan.mixInTrackTime, outGrid, inGrid)
            withContext(Dispatchers.IO) {
                save(pair, now.saved, ForkV2Cues.Edit(window = true), now) {
                    out = window.first
                    `in` = window.second
                }
            }
            to.limit == null
        }

    override suspend fun preview(pair: SongPair, at: (Double) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            val planned = plan(pair, 0.0)?.planned ?: return@withContext false
            temporary.mkdirs()
            val file = File(temporary, "preview.wav")
            try {
                val mix =
                    app.decode(pair.from, File(temporary, "preview-from.pcm"))?.use { a ->
                        app.decode(pair.to, File(temporary, "preview-to.pcm"))?.use { b ->
                            val job = currentCoroutineContext()
                            RenderedMix.render(a, b, planned, file) { job.ensureActive() }
                        }
                    }
                if (mix == null) return@withContext false
                val start = mix.secondOf(planned.mix.t0)
                val length = planned.plan.durationSec * mix.pace
                app.play(file, mix.pace, (start - AROUND_SEC).coerceAtLeast(0.0), (start + length + AROUND_SEC).coerceAtMost(mix.end)) { at((it - start) / mix.pace) }
                true
            } finally {
                // Windows can't delete it before the player has let go
                withContext(NonCancellable) {
                    var tries = 0
                    while (!file.delete() && file.exists() && tries++ < 20) delay(250)
                }
            }
        }

    private companion object {
        const val AROUND_SEC = 6.0
    }
}
