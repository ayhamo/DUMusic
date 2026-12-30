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
import com.maxrave.domain.fork.MoveHeld
import com.maxrave.domain.fork.MoveStep
import com.maxrave.domain.fork.QueueAnalysis
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionOverview
import com.maxrave.domain.fork.TransitionStudio
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import java.io.File
import java.nio.file.Files
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test

/** The PC's overview: the bands, the curves, what is drawn by hand and how far the analyses are. */
class OverviewTest {
    private val pair = SongPair("eeeeeeeeeee", "fffffffffff")
    private val folder = Files.createTempDirectory("overview").toFile()
    private val job = Job()
    private val store = BandStore(File(folder, "bands")) { println(it) }
    private val analysed = HashSet<String>()
    private val whole = ArrayList<Boolean>()
    private val watch = AnalysisWatch(store, { it in analysed }, 200) { whole += it }

    @Before
    fun shown() {
        TransitionStudio.show(true)
        AnalysisWatch.current.value = watch
    }

    @After
    fun leave() {
        TransitionStudio.show(false)
        AnalysisWatch.current.value = null
        job.cancel()
        ForkV2OverrideStore.reset(pair.from, pair.to)
        EditUndo.clear()
        folder.deleteRecursively()
    }

    /** Four seconds each of 60 Hz, 800 Hz and 8 kHz. */
    private fun tones(rate: Int = 44_100) =
        Tape(FloatArray(rate * 12) { n ->
            val hz = listOf(60.0, 800.0, 8000.0)[n / (rate * 4)]
            (0.5 * sin(2 * PI * hz * n / rate)).toFloat()
        }, rate)

    private fun steady(id: String, tempo: Double) =
        ForkV2Analysis().apply {
            fileKey = id
            durationSec = 200.0
            bpm = tempo
            beatIntervalSec = 60 / tempo
            firstDownbeatSec = 0.4
            gridConfidence = 1.0
            introEndSec = 30.0
            keyName = "C major"
            keyConfidence = 0.9
            camelotNum = 8
            camelotLetter = 'B'
            tailGrid =
                ForkV2Analysis.LocalGrid().also {
                    it.bpm = tempo
                    it.beatIntervalSec = 60 / tempo
                    it.firstDownbeatSec = 0.4
                    it.gridConfidence = 1.0
                }
        }

    private fun withStudio(block: suspend (SavedTransitions) -> Unit) =
        runBlocking {
            val songs = mapOf(pair.from to steady(pair.from, 120.0), pair.to to steady(pair.to, 122.0))
            val app =
                object : SavedTransitions.App {
                    override suspend fun analysis(id: String) = songs[id]

                    override suspend fun decode(id: String, into: File): PcmFile? = null

                    override suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit) = Unit
                }
            block(SavedTransitions(CoroutineScope(coroutineContext + job), MutableStateFlow(0), folder, app))
        }

    private suspend fun SavedTransitions.overview(at: Double = 0.0): TransitionOverview = assertNotNull(look(pair, at)).overview

    @Test
    fun aSoundIsInItsOwnBand() {
        val bands = SongBands.of(tones()) {}
        assertEquals(12 * SongBands.FPS, bands.size, 2)
        for ((band, sec) in listOf(SongBands.LOW to 2, SongBands.MID to 6, SongBands.HIGH to 10)) {
            val loud = (0..2).map { bands.loudest(it, sec * SongBands.FPS, sec * SongBands.FPS + 4) }
            println("BANDS at $sec s: $loud")
            assertTrue(loud[band] > 0.85f, "band $band: $loud")
            assertTrue(loud.filterIndexed { i, _ -> i != band }.all { it < 0.5f }, "band $band: $loud")
        }
    }

    private fun assertEquals(expected: Int, actual: Int, off: Int) = assertTrue(abs(expected - actual) <= off, "$expected, not $actual")

    @Test
    fun keptBandsAreReadAgain() {
        assertTrue(store.missing("a"))
        store.keep("a", tones()) {}
        assertTrue(!store.missing("a"))
        val again = assertNotNull(BandStore(File(folder, "bands")) {}.get("a"))
        assertTrue(again.bytes.contentEquals(store.get("a")!!.bytes))
        File(folder, "bands").listFiles()!!.single().writeText("broken")
        val other = BandStore(File(folder, "bands")) {}
        assertNull(other.get("a"))
        assertTrue(other.missing("a"))
        other.gaveUp("a", "for the test")
        assertTrue(!other.missing("a"))
    }

    @Test
    fun aClosedOverviewReadsNoBands() =
        withStudio { studio ->
            // all of the song: the mix may enter it anywhere
            store.keep(pair.to, Tape(FloatArray(8_000 * 200) { sin(2 * PI * 60 * it / 8_000).toFloat() / 2 }, 8_000)) {}
            assertTrue(studio.overview().to.low.any { it > 0 })
            TransitionStudio.show(false)
            assertTrue(studio.overview().to.low.all { it == 0f })
        }

    @Test
    fun undoIsOverOnceTheOverviewIsClosed() =
        withStudio { studio ->
            studio.draw(pair, DrawingChange.Start("volume"))
            assertTrue(studio.canUndo(pair))
            studio.shown(false)
            assertTrue(!studio.canUndo(pair) && studio.isEdited(pair))
        }

    @Test
    fun anOverviewNobodySeesKeepsItsUndo() =
        withStudio { studio ->
            studio.draw(pair, DrawingChange.Start("volume"))
            assertTrue(studio.canUndo(pair))
            TransitionStudio.rest()
            assertTrue(!TransitionStudio.detailed && studio.canUndo(pair))
            TransitionStudio.show(true)
            assertTrue(TransitionStudio.detailed && studio.canUndo(pair))
        }

    @Test
    fun bothSongsAreShownWithTheirCurves() =
        withStudio { studio ->
            store.keep(pair.from, tones()) {}
            val picture = assertNotNull(studio.look(pair, 0.0))
            val shown = picture.overview
            println("OVERVIEW ${picture.kind} ${picture.bars} bars, ${shown.start}..${shown.end}, beats ${shown.beats.size}, ${shown.from.curves.map { it.name }} ${shown.to.curves.map { it.name }}, bar ${shown.from.bar}, rate ${shown.to.rate}")
            assertEquals(shown.end, picture.seconds - shown.start, 1e-9)
            assertTrue(abs(shown.beats.size - picture.bars * 4) <= 1, "${shown.beats.size} beats in ${picture.bars} bars")
            assertEquals("volume", shown.from.curves.first().name)
            assertTrue((shown.from.curves + shown.to.curves).all { c -> c.heights.all { it in 0f..1f } })
            assertTrue(shown.from.curves.first().heights.first() > 0.9f && shown.to.curves.first().heights.last() > 0.9f)
            assertTrue(shown.from.rate in 0.9..1.1 && shown.to.rate in 0.9..1.1)
            assertTrue(picture.fromSec in shown.from.least..shown.from.most)
            assertTrue(!shown.placed && !studio.canUndo(pair) && !studio.isEdited(pair) && shown.lines.isEmpty())
            val facts = assertNotNull(studio.facts(pair.to))
            assertEquals("8B", facts.camelot)
            assertEquals(122.0, facts.bpm)
        }

    /** The marker runs at it: counted from the repeated seconds, it ran three times too fast through a loop. */
    @Test
    fun aRepeatedPartIsNoSlowSong() =
        withStudio { studio ->
            val lanes = mapOf("volume" to "overlap", "eq" to "none", "effect" to "none", "looping" to "loop4")
            val saved = mapOf("preset" to "custom", "bars" to 8.0, "lanes" to lanes)
            ForkV2OverrideStore.put(pair.from, pair.to, assertNotNull(ForkV2MixOverride.fromJson(saved)))
            val picture = assertNotNull(studio.look(pair, 0.0))
            assertTrue(picture.seconds > 10, "${picture.seconds} s")
            assertEquals(1.0, picture.overview.from.rate, 0.05)
        }

    @Test
    fun aCurveIsDrawnRepeatedAndUndone() =
        withStudio { studio ->
            suspend fun line(curve: String = "gain", outgoing: Boolean = true) = studio.overview().lines.single { it.curve == curve && it.outgoing == outgoing }

            suspend fun draw(points: List<Pair<Double, Double>>) = studio.draw(pair, DrawingChange.Line("gain", true, points))
            assertNull(studio.draw(pair, DrawingChange.Start("volume")), "start")
            val started = line().points
            assertTrue(studio.canUndo(pair) && started.isNotEmpty(), "started: $started")
            val at = studio.look(pair, 0.0)!!.seconds / 2 + 0.05
            val index = started.count { it.first < at }
            val added = started.toMutableList().apply { add(index, at to 0.25) }
            assertNull(draw(added), "add")
            assertEquals(added.size, line().points.size, "$added, then ${line().points}")
            assertEquals(at, line().points[index].first, 0.01)
            assertEquals(0.25, line().points[index].second, 0.001, "added")
            assertTrue(line().byHand, "the user drew it")
            assertNull(studio.draw(pair, DrawingChange.Delete("gain", true, index)), "delete")
            assertEquals(started.size, line().points.size, "deleted")
            repeat(started.size - 1) { assertNull(studio.draw(pair, DrawingChange.Delete("gain", true, 0)), "delete $it of $started") }
            assertEquals(DrawingRefusal.LAST_POINT, studio.draw(pair, DrawingChange.Delete("gain", true, 0)))
            assertEquals(DrawingRefusal.LAST_POINT, draw(emptyList()))
            assertEquals(DrawingRefusal.TOO_MANY_POINTS, draw(List(129) { it * 0.01 to 0.5 }))
            assertNull(draw(listOf(0.0 to 1.0)), "a point at the start")
            assertEquals(DrawingRefusal.TOO_MANY_POINTS, studio.draw(pair, DrawingChange.Repeat("gain", 0.0, 0.0001)))
            while (studio.canUndo(pair)) studio.draw(pair, DrawingChange.Undo)
            assertNull(ForkV2OverrideStore.get(pair.from, pair.to), "undone")
        }

    @Test
    fun aPointPastTheMixStopsAtItsEnd() =
        withStudio { studio ->
            studio.draw(pair, DrawingChange.Start("volume"))
            val seconds = studio.look(pair, 0.0)!!.seconds
            studio.draw(pair, DrawingChange.Line("gain", true, listOf(-5.0 to 1.0, 1.0 to 0.5, seconds + 9 to 0.0)))
            val points = studio.overview().lines.single { it.curve == "gain" && it.outgoing }.points
            assertEquals(3, points.size)
            assertEquals(0.0, points.first().first, 0.001)
            assertEquals(seconds, points.last().first, 0.02)
            val before = ForkV2OverrideStore.get(pair.from, pair.to)
            assertNull(studio.draw(pair, DrawingChange.Line("gain", true, listOf(1.0 to Double.NaN))))
            assertEquals(before?.volume, ForkV2OverrideStore.get(pair.from, pair.to)?.volume)
            assertEquals(points, studio.overview().lines.single { it.curve == "gain" && it.outgoing }.points)
        }

    @Test
    fun aShapePickedAfterADrawingComesBackToo() =
        withStudio { studio ->
            fun shapes() = runBlocking { studio.look(pair, 0.0)!!.shapes.associate { it.lane to it.now } }
            studio.draw(pair, DrawingChange.Start("volume"))
            studio.draw(pair, DrawingChange.Line("gain", true, listOf(0.0 to 1.0, 4.0 to 0.0)))
            studio.change(pair, TransitionChange.Shape("fx", "echo1OutEnd"))
            studio.change(pair, TransitionChange.Shape("fx", "none"))
            studio.draw(pair, DrawingChange.Undo)
            assertEquals("echo1OutEnd", shapes()["fx"])
            studio.draw(pair, DrawingChange.Undo)
            assertEquals("draw", shapes()["volume"])
            while (studio.canUndo(pair)) studio.draw(pair, DrawingChange.Undo)
            assertNull(ForkV2OverrideStore.get(pair.from, pair.to), "undone")
        }

    @Test
    fun customStartsFromAutomixsOwnCurvesAndAsksForNone() =
        withStudio { studio ->
            studio.change(pair, TransitionChange.Preset("custom"))
            assertTrue(studio.overview().lines.none { it.byHand }, "Automix made them")
            studio.change(pair, TransitionChange.Preset("melt"))
            assertTrue(!studio.canUndo(pair), "nothing of the user's went")
        }

    @Test
    fun aSongMovesByWholeBeatsAndKeepsItsNudge() =
        withStudio { studio ->
            suspend fun from() = studio.look(pair, 0.0)!!.fromSec

            suspend fun move(by: Double, step: MoveStep) = studio.place(pair, 0.0, outgoing = true, bySec = by, step = step)
            val start = from()
            assertNull(move(0.01, MoveStep.NUDGE))
            assertEquals(start + 0.01, from(), 0.002)
            assertNull(move(-0.95, MoveStep.BEATS))
            assertEquals(start + 0.01 - 1.0, from(), 0.002, "two beats of 120 BPM")
            assertNull(move(-0.33, MoveStep.FREE))
            assertEquals(start - 1.32, from(), 0.011)
            assertEquals(MoveHeld.ENDS_BEFORE_FIRST, move(500.0, MoveStep.BEATS))
            assertEquals(MoveHeld.PLAYED_ALREADY, studio.place(pair, 0.0, outgoing = true, bySec = -500.0, step = MoveStep.BEATS))
        }

    @Test
    fun nudgesReachTwoSeconds() =
        withStudio { studio ->
            var held: MoveHeld? = null
            var steps = 0
            while (held == null && steps < 300) {
                held = studio.place(pair, 0.0, outgoing = false, bySec = 0.01, step = MoveStep.NUDGE)
                if (held == null) steps++
            }
            assertEquals(MoveHeld.NUDGED_ENOUGH, held)
            assertTrue(steps <= 200, "$steps nudges")
        }

    @Test
    fun aDrawingThatWasReplacedComesBack() =
        withStudio { studio ->
            studio.draw(pair, DrawingChange.Start("eq"))
            studio.draw(pair, DrawingChange.Line("midDb", false, listOf(3.0 to 0.5)))
            suspend fun lines() = studio.overview().lines.map { it.curve to it.points }
            val drawn = lines()
            // the first drawing keeps Automix's other curves as drawn ones: a shape takes only its own lane's away
            val others = studio.overview().lines.filter { it.lane != "eq" }.map { it.curve to it.points }
            assertTrue(others.isNotEmpty() && others.size < drawn.size, "$drawn")
            for ((change, left) in listOf(TransitionChange.Preset("melt") to emptyList<Any>(), TransitionChange.Shape("eq", "none") to others, TransitionChange.Reset to emptyList<Any>())) {
                studio.change(pair, change)
                assertEquals(left, studio.overview().lines.map { it.curve to it.points }, "$change")
                studio.draw(pair, DrawingChange.Undo)
                assertEquals(drawn, studio.overview().lines.map { it.curve to it.points }, "$change")
            }
            // a lock only marks the edit: Undo goes on, back to before the line that was drawn
            studio.change(pair, TransitionChange.Lock(true))
            studio.draw(pair, DrawingChange.Undo)
            assertTrue(lines().isNotEmpty() && lines() != drawn)
            assertTrue(studio.look(pair, 0.0)!!.locked)
        }

    @Test
    fun theNextSongCanComeInLater() =
        withStudio { studio ->
            val into = studio.look(pair, 0.0)!!.toSec
            studio.change(pair, TransitionChange.Late(2.5))
            assertEquals(2.5, studio.overview().to.lateSec, 0.001)
            assertEquals(into, studio.look(pair, 0.0)!!.toSec, 0.01)
            assertTrue(studio.overview().placed)
            studio.change(pair, TransitionChange.Late(0.0))
            assertEquals(0.0, studio.overview().to.lateSec, 0.001)
            studio.change(pair, TransitionChange.Unplace)
            assertTrue(!studio.overview().placed)
        }

    @Test
    fun anAnalysisSaysHowFarItIs() {
        val before = watch.changes.value
        watch.want(listOf("a", "b", "c"))
        watch.want(listOf("a", "b", "c"))
        assertEquals(before + 1, watch.changes.value)
        analysed += "a"
        assertNull(watch.of("a"))
        assertNull(watch.of("elsewhere"))
        assertEquals(AnalysisProgress.Stage.WAITING, watch.of("b")!!.stage)
        watch.at("b", AnalysisProgress.Stage.FINDING)
        assertEquals(25, watch.of("b")!!.stage.percent)
        watch.at("c", AnalysisProgress.Stage.FAILED, "why")
        assertEquals("why", watch.of("c")!!.reason)
        watch.over("b")
        assertEquals(AnalysisProgress.Stage.WAITING, watch.of("b")!!.stage)
    }

    @Test
    fun theWholeQueueIsAnalysedOnceAndThenNoMore() {
        val songs = listOf("a", "b", "c", "d")
        analysed += "a"
        watch.want(songs.take(2))
        watch.analyseQueue(true)
        assertEquals(0, watch.queue().all)
        var left = emptyList<String>()
        watch.read(songs) { left = it }
        assertEquals(listOf("b", "c", "d"), left)
        assertEquals(AnalysisProgress.Stage.WAITING, watch.of("d")!!.stage)
        assertEquals(listOf(1, 0, 4), watch.queue().let { listOf(it.before, it.now, it.all) })
        watch.at("d", AnalysisProgress.Stage.TOO_LONG)
        watch.at("c", AnalysisProgress.Stage.FAILED, "why")
        assertEquals(QueueAnalysis.State.RUNNING, watch.queue().state)
        analysed += "b"
        watch.analysed("b")
        val end = watch.queue()
        assertEquals(QueueAnalysis.State.FINISHED, end.state)
        assertEquals(listOf(1, 1, 1, 1, 4), listOf(end.before, end.now, end.failed, end.tooLong, end.all))
        assertEquals(listOf(true, false), whole, "only this queue")
        assertEquals(4, end.done)
        watch.want(songs)
        assertEquals(QueueAnalysis.State.FINISHED, watch.queue().state)
        watch.want(songs + "e")
        assertEquals(QueueAnalysis.State.IDLE, watch.queue().state)
    }

    @Test
    fun theAnalysisOfTheQueueStops() {
        watch.analyseQueue(true)
        watch.read(listOf("a", "b")) {}
        watch.want(emptyList()) // as when Automix is turned off
        assertEquals(QueueAnalysis.State.RUNNING, watch.queue().state)
        watch.analyseQueue(false)
        assertEquals(QueueAnalysis.State.STOPPED, watch.queue().state)
        assertEquals(2, watch.queue().all)
        assertEquals(listOf(true, false), whole)
        watch.analysed("a") // it was in the middle
        assertEquals(QueueAnalysis.State.STOPPED to 1, watch.queue().let { it.state to it.now })
    }

    @Test
    fun aStopWhileTheQueueIsReadEndsItBeforeAnySong() {
        watch.analyseQueue(true)
        watch.analyseQueue(false)
        watch.read(listOf("a", "b")) { error("nothing is to begin") }
        assertEquals(QueueAnalysis.State.IDLE, watch.queue().state)
        watch.analyseQueue(true)
        watch.read(emptyList()) { error("there is nothing to begin") }
        assertEquals(QueueAnalysis.State.IDLE, watch.queue().state)
    }
}
