/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.AnalysisProgress
import com.maxrave.domain.fork.DrawingChange
import com.maxrave.domain.fork.DrawingRefusal
import com.maxrave.domain.fork.MixesUnsaved
import com.maxrave.domain.fork.MoveHeld
import com.maxrave.domain.fork.MoveStep
import com.maxrave.domain.fork.MusicEnd
import com.maxrave.domain.fork.QueueAnalysis
import com.maxrave.domain.fork.SavedLyrics
import com.maxrave.domain.fork.SongFacts
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import com.maxrave.domain.fork.TransitionStudio
import fork.automix.plan.ForkSongSpeed
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2Cues
import fork.automix.plan.ForkV2DrawEditor
import fork.automix.plan.ForkV2Drawing
import fork.automix.plan.ForkV2EditorGeometry
import fork.automix.plan.ForkV2MixFile
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Playing
import fork.automix.plan.ForkV2Sung
import fork.automix.plan.ForkV2Transition
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The transition overview and editor on top of the planner; what is changed goes to [ForkV2OverrideStore], where the players read it. */
class SavedTransitions(scope: CoroutineScope, private val analysed: StateFlow<Int>, private val temporary: File, private val app: App) : TransitionStudio {
    /** What the phone and the PC do in their own way. */
    interface App {
        suspend fun analysis(id: String): ForkV2Analysis?

        suspend fun decode(id: String, into: File): PcmFile?

        /** Plays [file] from [startSec] to [endSec] and says where it is; returns at the end, stops when cancelled, throws when it can't. */
        suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit)

        /** Makes [mix], the playing song's into the next, ready to be played at once. False when that fails; may take long. */
        suspend fun ready(pair: SongPair, mix: ForkV2Transition): Boolean = false

        /** Whether [play] takes a file of float samples. */
        val floats: Boolean get() = false

        /** The overview shows the playing song's mix, and [ready] may be asked for it soon; null: it no longer does. */
        fun warm(pair: SongPair?) = Unit
    }

    /**
     * A mix as it is shown. [from] and [to] are null while they aren't analysed, [saved] counts on this app's grid, and [note]
     * is what that changed. [passed]: the playing song is past it, and it is for the next time.
     */
    private class Look(
        val from: ForkV2Analysis?,
        val to: ForkV2Analysis?,
        val planned: ForkV2Transition,
        val saved: ForkV2MixOverride?,
        val note: String?,
        val passed: Boolean,
    ) {
        val analysed get() = from != null && to != null
    }

    private val watch get() = AnalysisWatch.current.value

    /** What the analyses are doing is only shown in the overview. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val steps = AnalysisWatch.current.flatMapLatest { watch -> watch?.changes?.map { if (TransitionStudio.detailed) it else 0 } ?: flowOf(0) }

    override val changes = combine(analysed, ForkV2OverrideStore.changes, steps, MusicEnd.changes, SavedLyrics.changes, ForkV2Playing.changes) { all -> all.sum() }.stateIn(scope, SharingStarted.Eagerly, 0)

    override fun shown(on: Boolean) {
        watch?.shown(on)
        if (on) return
        EditUndo.clear()
        app.warm(null)
    }

    override suspend fun look(pair: SongPair, positionSec: Double, lengthSec: Double): TransitionPicture? =
        withContext(Dispatchers.Default) {
            val playing = playing(pair, positionSec)
            val shown = playing ?: plan(pair, positionSec, lengthSec = lengthSec) ?: return@withContext null
            if (positionSec > 0 && TransitionStudio.detailed) app.warm(pair)
            val saved = if (playing == null) shown.saved else folded(pair, shown.from).ov // an edit made during it, for the next time
            TransitionPainter(shown.planned, shown.from, shown.to).paint(saved, bands(pair, shown, positionSec))
        }

    /**
     * The mix the player is in or has made ready, so that what is shown is what will be heard, also when lyrics or a better
     * analysis come after it was made. Not one that an edit has just outdated: the player is planning another.
     */
    private suspend fun playing(pair: SongPair, positionSec: Double): Look? {
        val mix = told(pair) ?: return null
        if (!isLate(mix, positionSec)) return ready(pair, positionSec)
        return Look(app.analysis(pair.from), app.analysis(pair.to), mix.transition, mix.saved, note = null, passed = false)
    }

    /** The mix the player has made ready, while an edit still changes it. */
    private suspend fun ready(pair: SongPair, positionSec: Double): Look? {
        val mix = told(pair)?.takeUnless { it.outdated || positionSec <= 0 || isLate(it, positionSec) } ?: return null
        val from = app.analysis(pair.from) ?: return null
        val to = app.analysis(pair.to) ?: return null
        val saved = folded(pair, from)
        return Look(from, to, mix.transition, saved.ov, saved.note, passed = false)
    }

    private fun told(pair: SongPair) = ForkV2Playing.now?.takeIf { it.fromId == pair.from && it.toId == pair.to }

    private fun isLate(mix: ForkV2Playing.Mix, positionSec: Double) = mix.heard || positionSec >= heardFrom(mix.transition) - ForkV2Automix.LATCH_LEAD_SEC

    private fun bands(pair: SongPair, shown: Look, positionSec: Double): OverviewPainter.Bands {
        val bands = watch?.bands?.takeIf { TransitionStudio.detailed }
        return OverviewPainter.Bands(
            from = bands?.get(pair.from),
            to = bands?.get(pair.to),
            positionSec = if (shown.passed) 0.0 else positionSec,
            noLoop = if (shown.planned.plan.style == "loop" || !shown.analysed) null else noLoop(pair, shown),
            byHand = { EditUndo.byHand(pair, it) },
            drawn = shown.saved,
            note = shown.note,
            passed = shown.passed,
            heardFrom = heardFrom(shown.planned),
        )
    }

    private class NoLoop(val of: List<Any?>, val why: String?)

    @Volatile
    private var searched: NoLoop? = null

    /** The search is made anew only when something it goes by has changed, where the songs are sung included: the overview asks at every step of the queue. */
    private fun noLoop(pair: SongPair, shown: Look): String? {
        val from = shown.from ?: return null
        val to = shown.to ?: return null
        val sung = ForkV2Sung.liveLoopSung(pair.from, pair.to)
        fun spans(of: Array<DoubleArray>?) = of?.map { it.asList() }
        val of = listOf(pair, from.fileKey, to.fileKey, ForkSongSpeed.key(pair.from, pair.to), analysed.value, spans(sung.out), spans(sung.`in`))
        searched?.takeIf { it.of == of }?.let { return it.why }
        val why =
            try {
                ForkV2Automix.noLoop(pair.from, pair.to, from, to)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                e.toString() // then it can't be played either
            }
        searched = NoLoop(of, why)
        return why
    }

    override fun heard(): SongPair? = ForkV2Playing.now?.takeIf { it.heard }?.let { SongPair(it.fromId, it.toId) }

    override fun heardSec(pair: SongPair): Double? = told(pair)?.takeIf { it.heard }?.let { mix -> mix.second()?.let { it - mix.transition.mix.t0 } }

    override fun isEdited(pair: SongPair): Boolean = ForkV2OverrideStore.get(pair.from, pair.to) != null

    override fun canUndo(pair: SongPair): Boolean = EditUndo.has(pair)

    override fun unsaved(): MixesUnsaved? =
        when (ForkV2OverrideStore.trouble) {
            ForkV2OverrideStore.Trouble.UNREADABLE -> MixesUnsaved.UNREADABLE
            ForkV2OverrideStore.Trouble.NOT_WRITTEN -> MixesUnsaved.NOT_WRITTEN
            null -> null
        }

    override suspend fun facts(id: String): SongFacts? =
        withContext(Dispatchers.IO) {
            app.analysis(id)?.let { a ->
                val sure = a.keyConfidence >= SURE_KEY
                val camelot = if (a.camelotNum > 0) "${a.camelotNum}${a.camelotLetter}" else camelotOf(a.keyName)
                SongFacts(
                    bpm = a.bpm.takeIf { it.isFinite() } ?: 0.0,
                    camelot = camelot.takeIf { sure },
                    key = a.keyName.takeIf { sure },
                    seconds = a.durationSec,
                )
            }
        }

    override suspend fun progress(id: String): AnalysisProgress? = withContext(Dispatchers.IO) { watch?.of(id) }

    override fun analyseQueue(on: Boolean) {
        watch?.analyseQueue(on)
    }

    override suspend fun queueAnalysis(): QueueAnalysis? = withContext(Dispatchers.IO) { watch?.queue() }

    /** What the user saved for [pair], its beats and bars counted on this app's grid of the first song (mix-file.md rule 4). */
    private suspend fun folded(pair: SongPair): Fold = folded(pair, app.analysis(pair.from))

    private fun folded(pair: SongPair, from: ForkV2Analysis?) = folded(ForkV2OverrideStore.get(pair.from, pair.to), from)

    private fun folded(saved: ForkV2MixOverride?, from: ForkV2Analysis?): Fold {
        val bpm = ForkV2EditorGeometry.editorGrid(from, true)?.bpm
        if (saved == null || bpm == null || !(saved.gridBpm > 0)) return Fold(saved, null)
        val fold = ForkV2MixFile.fold(saved, bpm)
        if (fold.k != null && fold.ov !== saved) return Fold(fold.ov, fold.note)
        // with nothing to count yet its tempo is still the file's, on which a length picked next would count
        val tempo = ForkV2MixFile.fold(ForkV2MixOverride().apply { bars = 4; gridBpm = saved.gridBpm }, bpm).ov!!.gridBpm
        return Fold(if (tempo == saved.gridBpm) saved else saved.copy().apply { gridBpm = tempo }, null)
    }

    private class Fold(val ov: ForkV2MixOverride?, val note: String?)

    /**
     * The mix from the playing song at [positionSec], or, when none is left there, the one it has the next time. Null while
     * a song isn't analysed and the user saved nothing. Throws what the planner throws.
     */
    private suspend fun plan(pair: SongPair, positionSec: Double, lengthSec: Double = 0.0, instead: ForkV2MixOverride? = null): Look? {
        val from = app.analysis(pair.from)
        val to = app.analysis(pair.to)
        val saved = if (instead == null) folded(pair, from) else Fold(instead, null)
        val length = ForkV2Automix.endOf(pair.from, from?.durationSec ?: lengthSec, saved.ov)
        if ((from == null || to == null) && (saved.ov == null || !(length > 0))) return null
        check(pair.from != pair.to) { ForkV2Automix.SAME_SONG }
        fun planned(sec: Double) = ForkV2Automix.planShown(pair.from, pair.to, from, to, length, sec, saved.ov)
        val now = planned(positionSec)
        val passed = positionSec > 0 && (now.plan.mixOutTrackTime >= length - ENDS_SEC || heardFrom(now) < positionSec + ForkV2Automix.LATCH_LEAD_SEC - 0.01)
        return Look(from, to, if (passed) planned(0.0) else now, saved.ov, saved.note, passed)
    }

    /** What an edit starts from: the mix that is shown, else as [plan]. It needs both songs analysed: nothing is changed, rather than an app that closes. */
    private suspend fun edited(pair: SongPair, positionSec: Double, instead: ForkV2MixOverride? = null): Look? =
        try {
            ((if (instead == null) ready(pair, positionSec) else null) ?: plan(pair, positionSec, instead = instead))?.takeIf { it.analysed }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }

    private fun heardFrom(of: ForkV2Transition) = of.plan.mixOutTrackTime - if (of.plan.style == "blend") of.plan.rampSongSec else 0.0

    /** One edit after the other: each starts from what the one before saved. */
    private val edits = Mutex()

    override suspend fun change(pair: SongPair, change: TransitionChange, positionSec: Double) = edits.withLock { changed(pair, change, positionSec) }

    private suspend fun changed(pair: SongPair, change: TransitionChange, positionSec: Double) =
        withContext(Dispatchers.IO) {
            if (!ForkV2OverrideStore.canSave()) return@withContext
            val saved = folded(pair).ov
            if (loses(pair, saved, change)) EditUndo.replaced(pair, saved)
            when (change) {
                is TransitionChange.Preset -> {
                    val shown = if (change.name == "custom") shown(pair, saved, positionSec) else null
                    save(pair, saved, ForkV2Cues.Edit(preset = true), shown) { preset = change.name.takeIf { it != "auto" }; if (change.name == "custom") lanes(pair, saved, shown) }
                }
                is TransitionChange.Bars -> save(pair, saved, ForkV2Cues.Edit(bars = true)) { bars = change.bars }
                is TransitionChange.BeatMatch -> save(pair, saved, ForkV2Cues.Edit(beatMatch = true)) { beatMatch = change.name }
                is TransitionChange.Shape -> {
                    val shown = shown(pair, saved, positionSec)
                    save(pair, saved, ForkV2Cues.Edit(preset = true), shown) {
                        preset = "custom"
                        lanes(pair, saved, shown)
                        setLane(change.lane, change.name)
                    }
                }
                is TransitionChange.Late -> late(pair, saved, change.sec, positionSec)
                TransitionChange.Unplace -> save(pair, saved, ForkV2Cues.Edit(window = true)) { out = null; `in` = null }
                is TransitionChange.Lock -> ForkV2OverrideStore.setLocked(pair.from, pair.to, change.on)
                TransitionChange.Reset -> ForkV2OverrideStore.reset(pair.from, pair.to)
            }
            Unit
        }

    /** Whether [change] takes away what was drawn by hand or all of an edit, or lies between a drawing and its Undo. */
    private fun loses(pair: SongPair, saved: ForkV2MixOverride?, change: TransitionChange) =
        when (change) {
            is TransitionChange.Preset -> EditUndo.has(pair) || (change.name != "custom" && drawnByHand(pair, saved, null))
            is TransitionChange.Shape -> EditUndo.has(pair) || drawnByHand(pair, saved, change.lane)
            TransitionChange.Reset -> saved != null
            // each gives a build-up back to Automix, all of it
            is TransitionChange.Bars -> isBuildUp(saved) && change.bars != saved?.bars
            is TransitionChange.BeatMatch -> isBuildUp(saved) && change.name != saved?.beatMatchOrAuto()
            TransitionChange.Unplace -> isBuildUp(saved)
            else -> false
        }

    private fun isBuildUp(saved: ForkV2MixOverride?) = ForkV2Cues.isRoll(saved?.cuesOut)

    private fun drawnByHand(pair: SongPair, saved: ForkV2MixOverride?, lane: String?) =
        ForkV2DrawEditor.replacedDrawings(saved, lane).any { EditUndo.byHand(pair, saved!!.drawing(it)!!) }

    private suspend fun late(pair: SongPair, saved: ForkV2MixOverride?, sec: Double, positionSec: Double) {
        val now = edited(pair, positionSec) ?: return
        val plan = now.planned.plan
        if (plan.style == "loop") return
        val (outGrid, inGrid) = ForkV2EditorGeometry.editorGrid(now.from, true) to ForkV2EditorGeometry.editorGrid(now.to, false)
        val at = saved?.`in` ?: ForkV2EditorGeometry.positionOf(plan.mixInTrackTime, inGrid, false, false)
        val wanted = (sec.coerceIn(0.0, LATEST_SEC) * 1000).roundToInt() / 1000.0
        if (wanted == at.delaySec) return
        val old = saved?.copy()?.apply { `in` = null } // else the old late entry would be kept for a 0
        val window =
            ForkV2EditorGeometry.windowWith(
                old, false, ForkV2MixOverride.Position(at.bar, at.beat, at.nudgeMs, at.sec, wanted),
                plan.mixOutTrackTime, plan.mixInTrackTime, outGrid, inGrid,
            )
        save(pair, saved, ForkV2Cues.Edit(window = true), now) {
            out = window.first
            `in` = window.second
        }
    }

    override suspend fun draw(pair: SongPair, change: DrawingChange, positionSec: Double): DrawingRefusal? =
        edits.withLock { withContext(Dispatchers.IO) { drawn(pair, change, positionSec) } }

    private suspend fun drawn(pair: SongPair, change: DrawingChange, positionSec: Double): DrawingRefusal? {
        if (!ForkV2OverrideStore.canSave()) return null
        val saved = folded(pair).ov
        if (change == DrawingChange.Undo) {
            // taken before it is saved: what is shown next asks whether there is more to undo
            val step = EditUndo.take(pair) ?: return null
            put(pair, ForkV2DrawEditor.undone(saved, step))
            return null
        }
        val lane = laneOf(change)
        if (lane !in ForkV2Drawing.KEYS) return null
        val planned = edited(pair, positionSec) ?: return null
        val base = (saved?.copy() ?: ForkV2MixOverride()).apply { preset = "custom" }
        val now =
            if (planned.planned.plan.style != "loop" && !(planned.planned.plan.leadSec > 0)) {
                base.lanes(pair, saved, if (saved?.preset == "custom") null else planned)
                planned
            } else {
                // a loop mix has no curves, and a quiet opening's length can't be kept: what Custom plays in its place is drawn on
                if (change !is DrawingChange.Start) return null
                base.lanes(null)
                edited(pair, positionSec, base)?.takeIf { it.planned.plan.style != "loop" } ?: return null
            }
        val plan = now.planned.plan
        val context = ForkV2DrawEditor.ctx(plan, ForkV2EditorGeometry.editorGrid(now.from, true))
        val was = base.drawing(lane!!)
        val before = ForkV2DrawEditor.startDrawing(lane, base, plan.durationSec, context).let { if (was == null) ForkV2Cues.thinned(it) else it }
        val after =
            when (change) {
                is DrawingChange.Line -> {
                    if (change.points.any { (sec, height) -> !sec.isFinite() || !height.isFinite() }) return null
                    if (change.points.size > ForkV2Drawing.MAX_POINTS) return DrawingRefusal.TOO_MANY_POINTS
                    if (change.points.isEmpty() && change.curve == "gain") return DrawingRefusal.LAST_POINT
                    before.with(change.curve, change.outgoing, line(change, plan.durationSec, before.unit, context))
                }
                is DrawingChange.Delete -> {
                    val points = before.points(change.curve, change.outgoing)
                    if (change.index !in points.indices) return null
                    before.with(change.curve, change.outgoing, ForkV2DrawEditor.delete(change.curve, points, change.index) ?: return DrawingRefusal.LAST_POINT)
                }
                is DrawingChange.Repeat ->
                    ForkV2DrawEditor.repeat(before, change.curve, change.from, change.length, context.x(plan.durationSec, before.unit))
                        ?: return DrawingRefusal.TOO_MANY_POINTS
                else -> before
            }
        if (after === before && saved?.drawing(lane) != null) return null // drawn already, or nothing to repeat
        val pinned = ForkV2DrawEditor.pinnedBars(saved, plan)
        val edited =
            edited(saved, ForkV2Cues.Edit(preset = true), now.takeIf { saved?.preset != "custom" }) {
                preset = "custom"
                for (k in ForkV2MixOverride.LANES) setLane(k, base.laneName(k), base.drawing(k))
                setLane(lane, null, after)
                if (pinned > 0) bars = pinned
            }
        EditUndo.drawn(pair, saved, edited)
        put(pair, edited)
        return null
    }

    private fun laneOf(change: DrawingChange) =
        when (change) {
            is DrawingChange.Start -> change.lane
            is DrawingChange.Line -> ForkV2Drawing.CURVES[change.curve]?.lane
            is DrawingChange.Delete -> ForkV2Drawing.CURVES[change.curve]?.lane
            is DrawingChange.Repeat -> ForkV2Drawing.CURVES[change.curve]?.lane
            DrawingChange.Undo -> null
        }

    /** The points of [change] as a drawing has them: inside the mix, in order, and never a third in one place. */
    private fun line(change: DrawingChange.Line, seconds: Double, unit: String, context: ForkV2DrawEditor.Ctx): Array<DoubleArray> {
        val points = change.points.map { (sec, height) -> ForkV2DrawEditor.pointAt(change.curve, context.x(sec.coerceIn(0.0, seconds), unit), height, unit, free = true) }.sortedBy { it[0] }
        return points.filterIndexed { i, p -> i < 2 || points[i - 2][0] != p[0] }.toTypedArray()
    }

    /** The mix for [pair] as it plays, which the first change of its curves starts from; null once [saved] has its own. */
    private suspend fun shown(pair: SongPair, saved: ForkV2MixOverride?, positionSec: Double): Look? =
        if (saved?.preset == "custom") null else edited(pair, positionSec)

    /** The curves [saved] has now, or those Automix made for [shown], as the custom ones to start from; drawn ones stay as they are. */
    private fun ForkV2MixOverride.lanes(pair: SongPair, saved: ForkV2MixOverride?, shown: Look?) {
        if (saved?.preset == "custom") return
        if (shown != null && (saved?.presetOrAuto() ?: "auto") == "auto" && ForkV2Cues.autoLanes(this, shown.planned.plan, ForkV2EditorGeometry.editorGrid(shown.from, true))) {
            return EditUndo.seeded(pair, this)
        }
        lanes(saved)
    }

    private fun ForkV2MixOverride.lanes(of: ForkV2MixOverride?) {
        val now = ForkV2EditorGeometry.lanesNow(of)
        ForkV2MixOverride.LANES.forEachIndexed { k, lane -> setLane(lane, now[k]) }
    }

    private fun save(pair: SongPair, saved: ForkV2MixOverride?, edit: ForkV2Cues.Edit, shown: Look? = null, change: ForkV2MixOverride.() -> Unit) =
        put(pair, edited(saved, edit, shown, change))

    private fun edited(saved: ForkV2MixOverride?, edit: ForkV2Cues.Edit, shown: Look?, change: ForkV2MixOverride.() -> Unit): ForkV2MixOverride? =
        ForkV2EditorGeometry.edited(saved, edit.preset) {
            change()
            val (outGrid, inGrid) = ForkV2EditorGeometry.editorGrid(shown?.from, true) to ForkV2EditorGeometry.editorGrid(shown?.to, false)
            ForkV2Cues.edited(saved, this, edit, shown?.planned?.plan, outGrid, inGrid)
        }

    private fun put(pair: SongPair, edited: ForkV2MixOverride?) {
        if (edited == null) ForkV2OverrideStore.reset(pair.from, pair.to) else ForkV2OverrideStore.put(pair.from, pair.to, edited)
    }

    override suspend fun place(pair: SongPair, positionSec: Double, outgoing: Boolean, bySec: Double, step: MoveStep): MoveHeld? =
        edits.withLock { withContext(Dispatchers.Default) { placed(pair, positionSec, outgoing, bySec, step) } }

    private suspend fun placed(pair: SongPair, positionSec: Double, outgoing: Boolean, bySec: Double, step: MoveStep): MoveHeld? {
        if (!ForkV2OverrideStore.canSave()) return null
        val now = edited(pair, positionSec) ?: return null
        val plan = now.planned.plan
        if (plan.style == "loop" || !bySec.isFinite()) return null
        val limits = ForkV2EditorGeometry.windowLimits(plan, now.from, now.to, ForkV2EditorGeometry.earliestMove(plan, if (now.passed) 0.0 else positionSec))
        val lo = limits.lo(outgoing)
        val hi = limits.hi(outgoing)
        val outGrid = ForkV2EditorGeometry.editorGrid(now.from, true)
        val inGrid = ForkV2EditorGeometry.editorGrid(now.to, false)
        val grid = if (outgoing) outGrid else inGrid
        val planned = if (outgoing) plan.mixOutTrackTime else plan.mixInTrackTime
        // as saved, with its nudge, unless the planner had to put it elsewhere (its own kick lock moves a song by less)
        val at = (if (outgoing) now.saved?.out else now.saved?.`in`)?.takeIf { abs(it.sec - planned) < SAME_PLACE_SEC } ?: ForkV2EditorGeometry.positionOf(planned, grid, false, false)
        val early = if (outgoing) MoveHeld.PLAYED_ALREADY else MoveHeld.STARTS_THERE
        val late = if (outgoing) MoveHeld.ENDS_BEFORE_FIRST else MoveHeld.ENDS_BEFORE_NEXT
        val to =
            if (step == MoveStep.NUDGE) {
                val forward = bySec > 0
                if (ForkV2EditorGeometry.nudged(at, if (forward) 1 else -1) == null) return MoveHeld.NUDGED_ENOUGH
                ForkV2EditorGeometry.nudge(at, if (forward) 1 else -1, lo, hi, outgoing).pos ?: return if (forward) late else early
            } else {
                val beat = grid?.beatSec?.takeIf { it > 0 && step == MoveStep.BEATS && plan.style != "crossfade" && now.saved?.beatMatch != "off" }
                val sec =
                    if (beat == null) {
                        ((at.sec + bySec) * 100).roundToInt() / 100.0
                    } else {
                        val beats = (bySec / beat).roundToInt()
                        // the last whole beat inside, when there is one on this side of where the song is
                        val least = ceil((lo - at.sec) / beat - 1e-6)
                        val most = floor((hi - at.sec) / beat + 1e-6)
                        at.sec + (if (least > most) beats.toDouble() else beats.toDouble().coerceIn(least, most)) * beat
                    }
                ForkV2EditorGeometry.positionOf(sec.coerceIn(lo, hi), grid, false, false).also { it.delaySec = at.delaySec }
            }
        val window = ForkV2EditorGeometry.windowWith(now.saved, outgoing, to, plan.mixOutTrackTime, plan.mixInTrackTime, outGrid, inGrid)
        if (abs(to.sec - at.sec) > 1e-6) {
            withContext(Dispatchers.IO) {
                save(pair, now.saved, ForkV2Cues.Edit(window = true), now) {
                    out = window.first
                    `in` = window.second
                }
            }
        }
        val wanted = at.sec + bySec
        return if (step == MoveStep.NUDGE) null else if (wanted < lo - 0.01) early else if (wanted > hi + 0.01) late else null
    }

    override suspend fun preview(pair: SongPair, at: (Double) -> Unit): Boolean =
        withContext(Dispatchers.IO) {
            val planned = edited(pair, 0.0)?.planned ?: return@withContext false
            temporary.mkdirs()
            val file = File(temporary, "preview.wav")
            try {
                val opened = ConcurrentLinkedQueue<PcmFile>()
                suspend fun decoded(id: String, name: String): PcmFile? = app.decode(id, File(temporary, name))?.also { opened.add(it) }
                val mix =
                    try {
                        coroutineScope {
                            val from = async { decoded(pair.from, "preview-from.pcm") }
                            val to = async { decoded(pair.to, "preview-to.pcm") }
                            val a = from.await()
                            if (a == null) to.cancel()
                            val b = if (a == null) null else to.await()
                            if (a == null || b == null) return@coroutineScope null
                            val job = currentCoroutineContext()
                            RenderedMix.render(a, b, planned, file, app.floats) { job.ensureActive() }
                        }
                    } finally {
                        opened.forEach { it.close() } // also the one that was ready when the other failed or the preview was left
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

    override suspend fun hearFrom(pair: SongPair, positionSec: Double): Double? {
        val mix = withContext(Dispatchers.Default) { edited(pair, positionSec) }?.takeUnless { it.passed }?.planned ?: return null
        val ready =
            withTimeoutOrNull(READY_MS) {
                try {
                    app.ready(pair, mix)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    false // the player makes it ready in its own time
                }
            } == true
        val ramp = mix.plan.mixOutTrackTime - heardFrom(mix)
        return (heardFrom(mix) - if (ready) SOON_SEC else MAKING_SEC + ramp).coerceAtLeast(0.0)
    }

    private companion object {
        const val READY_MS = 5000L

        /** How long before it is heard a mix that is ready is joined, and one that must still be made ready. */
        const val SOON_SEC = 10.0
        const val MAKING_SEC = 21.0

        /** No mix can begin in the last bit of a song. */
        const val ENDS_SEC = 0.3
        const val AROUND_SEC = 6.0
        const val LATEST_SEC = 60.0
        const val SAME_PLACE_SEC = 0.05

        /** Below this a key is a guess, as Best Mix has it. */
        const val SURE_KEY = 0.5
    }
}
