/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.DrawingChange
import com.maxrave.domain.fork.MoveStep
import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2Cues
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Playing
import fork.automix.plan.ForkV2Sung
import fork.automix.plan.ForkV2Transition
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

/** The overview and the editor on two made songs, from the analysis to the preview's file. */
class SavedTransitionsTest {
    private val rate = 44_100
    private val pair = SongPair("aaaaaaaaaaa", "bbbbbbbbbbb")
    private val songs =
        mapOf(
            pair.from to Tape(MadeSong(200.0, "drums", listOf(MadeSong.Part(0.4, 120.0))).render()),
            pair.to to Tape(MadeSong(190.0, "drums", listOf(MadeSong.Part(0.9, 124.0))).render()),
        )
    private val played = ArrayList<Double>()
    private val folder = Files.createTempDirectory("transitions").toFile()

    /** Holds an edit up while it plans. */
    private var hold: CompletableDeferred<Unit>? = null

    private inner class App(private val analyses: Map<String, ForkV2Analysis>) : SavedTransitions.App {
        override suspend fun analysis(id: String): ForkV2Analysis? {
            hold?.await()
            return analyses[id]
        }

        override suspend fun decode(id: String, into: File): PcmFile? {
            val song = songs.getValue(id)
            return PcmWriter(into, 900.0).use { w ->
                w.begin(0.0, song.rate)
                val all = FloatArray(song.frames.toInt() * 2)
                song.read(0, song.frames.toInt(), all)
                w.push(all, song.frames.toInt())
                w.finish()
            }
        }

        override suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit) {
            assertTrue(file.length() > (endSec * rate).toLong() * 4)
            at(startSec)
            at(endSec)
        }
    }

    /**
     * A loop from our own beats, key and loudness. Who sings is set by hand, to have both cases.
     */
    @Test
    fun songsWithoutSingingCanLoop() {
        val loop = ForkV2MixOverride.fromJson(mapOf("v" to 1.0, "preset" to "loop"))
        val made = loadModels().use { m -> SongAnalyzer(m.beats, m.vocals).let { s -> songs.map { (id, song) -> s.analyse(id, song) } } }
        fun plan(voice: Float): ForkV2Transition {
            made.forEach { a -> a.vocals.forEach { it.curve.fill(voice) } }
            return ForkV2Automix.planBlend(pair.from, pair.to, made[0], made[1], made[0].durationSec, 30.0, loop)
        }
        val instrumental = plan(voice = 0f)
        println("MEASURED LOOP ${instrumental.plan.warnings} ${instrumental.plan.loop}")
        assertEquals("loop", instrumental.plan.style)
        val sung = plan(voice = 1f)
        assertTrue(sung.plan.style != "loop" && sung.plan.warnings!!.any { it.startsWith("no loop mix: ") }, "${sung.plan.warnings}")
    }

    /** A song with a steady beat, made up without the models. */
    private fun steady(id: String, seconds: Double, tempo: Double) =
        ForkV2Analysis().apply {
            fileKey = id
            durationSec = seconds
            bpm = tempo
            beatIntervalSec = 60 / tempo
            firstDownbeatSec = 0.4
            gridConfidence = 1.0
            introEndSec = 30.0
            tailGrid =
                ForkV2Analysis.LocalGrid().also {
                    it.bpm = tempo
                    it.beatIntervalSec = 60 / tempo
                    it.firstDownbeatSec = 0.4
                    it.gridConfidence = 1.0
                }
        }

    private val steadyPair = SongPair("ccccccccccc", "ddddddddddd")

    private val steadySongs get() = steady(steadyPair.from, 200.0, 120.0) to steady(steadyPair.to, 190.0, 122.0)

    /** Steady songs without singing; the next one's bass and level come in at 32.4 s, so Automix builds up to it. */
    private fun droppingSongs(at: Double = 32.4) =
        listOf(steadyPair.from to 0.0, steadyPair.to to at).map { (id, drop) ->
            steady(id, 200.0, 120.0).apply {
                introEndSec = drop
                outroStartSec = 180.0
                energyCurve = DoubleArray(25) { 1.0 }
                energy = 1.0
                keyName = "C major"
                keyConfidence = 0.9
                loudnessCurve = ForkV2Analysis.Curve().also { c -> c.start = 0.0; c.step = 0.1; c.values = DoubleArray(2000) { if (it / 10.0 < drop) -16.0 else -10.0 } }
                bassCurve = ForkV2Analysis.Curve().also { c -> c.start = 0.0; c.step = 0.25; c.values = DoubleArray(800) { if (it / 4.0 < drop) 0.4 else 0.6 } }
                vocals = mutableListOf(ForkV2Analysis.VocalWindow().also { w -> w.startSec = 0.0; w.fps = 20.0; w.curve = FloatArray(4000) { 0.02f } })
            }
        }.let { it[0] to it[1] }

    private fun withSteadySongs(songs: Pair<ForkV2Analysis, ForkV2Analysis> = steadySongs, block: suspend CoroutineScope.(SavedTransitions) -> Unit) {
        val analyses = mapOf(steadyPair.from to songs.first, steadyPair.to to songs.second)
        val job = Job()
        try {
            runBlocking { block(SavedTransitions(CoroutineScope(coroutineContext + job), MutableStateFlow(0), folder, App(analyses))) }
        } finally {
            job.cancel()
            ForkV2Automix.kickLock = null
            ForkV2OverrideStore.reset(steadyPair.from, steadyPair.to)
            folder.deleteRecursively()
        }
    }

    /** One song's curve over the mix. */
    private fun TransitionPicture.curve(name: String, outgoing: Boolean) = (if (outgoing) overview.from else overview.to).curves.single { it.name == name }.heights

    @Test
    fun aMoveNearTheEndIsOfTheMixThatIsShown() =
        withSteadySongs { studio ->
            val auto = assertNotNull(studio.look(steadyPair, 0.0))
            val late = assertNotNull(studio.look(steadyPair, 197.0))
            assertTrue(late.overview.passed && !auto.overview.passed, "that mix is over for this time")
            assertEquals(auto.fromSec, late.fromSec, 0.0011)
            for (outgoing in listOf(false, true)) {
                assertNull(studio.place(steadyPair, 197.0, outgoing, bySec = 0.01, step = MoveStep.NUDGE))
                val saved = assertNotNull(ForkV2OverrideStore.get(steadyPair.from, steadyPair.to))
                assertEquals(auto.fromSec + if (outgoing) 0.01 else 0.0, saved.out!!.sec, 0.0011)
                assertEquals(auto.toSec + if (outgoing) 0.0 else 0.01, saved.`in`!!.sec, 0.0011)
                ForkV2OverrideStore.reset(steadyPair.from, steadyPair.to)
            }
        }

    @Test
    fun anEditedBuildUpStaysOne() =
        withSteadySongs(droppingSongs()) { studio ->
            fun saved() = ForkV2OverrideStore.get(steadyPair.from, steadyPair.to)
            fun roll() = saved()?.cuesOut?.map { it.toList() }
            suspend fun look() = assertNotNull(studio.look(steadyPair, 0.0))
            studio.change(steadyPair, TransitionChange.Bars(8))
            val auto = look()
            studio.change(steadyPair, TransitionChange.Shape("eq", "none"))
            val roll = assertNotNull(roll(), "${auto.kind}, ${auto.bars} bars, ${auto.fromSec} > ${auto.toSec} ${auto.overview.warnings}")
            assertTrue(ForkV2Cues.isRoll(saved()!!.cuesOut))
            val edited = look()
            assertEquals(auto.fromSec, edited.fromSec, 0.0011)
            assertEquals(auto.toSec, edited.toSec, 0.0011)
            assertEquals(auto.bars, edited.bars)
            assertTrue(edited.overview.warnings.none { "build-up" in it || "cue" in it }, "${edited.overview.warnings}")
            assertTrue(edited.overview.buildUp)
            val (was, now) = auto.curve("volume", true) to edited.curve("volume", true)
            for (i in was.indices) if (was[i] == 1f) assertTrue(now.slice((i - 1).coerceAtLeast(0)..(i + 1).coerceAtMost(now.lastIndex)).max() > 0.95f, "A's fader at point $i")
            assertNull(studio.place(steadyPair, 0.0, outgoing = true, bySec = -2.0, step = MoveStep.FREE))
            assertEquals(roll.map { it[1] - 2 }, roll()!!.map { it[1] })
            studio.change(steadyPair, TransitionChange.Bars(4))
            assertNull(roll())
            assertNull(saved()!!.out)
            studio.change(steadyPair, TransitionChange.Reset)
            // moved first
            studio.change(steadyPair, TransitionChange.Bars(8))
            assertNull(studio.place(steadyPair, 0.0, outgoing = false, bySec = 0.01, step = MoveStep.NUDGE))
            assertEquals(roll, roll())
            studio.change(steadyPair, TransitionChange.Preset("blend"))
            assertNull(roll())
        }

    /** The place is searched for only while nothing is drawn: the first curve changed keeps what was shown. */
    @Test
    fun theFirstCurveChangedMovesNothing() =
        // (the playing song sings all through, so there is nothing to loop)
        withSteadySongs(droppingSongs(at = 0.0).also { (from, _) -> from.vocals.single().curve.fill(0.9f) }) { studio ->
            fun saved() = ForkV2OverrideStore.get(steadyPair.from, steadyPair.to)
            suspend fun look() = assertNotNull(studio.look(steadyPair, 0.0))
            assertEquals("blend", look().kind)
            assertNull(saved(), "looking saves nothing")
            for (preset in listOf("auto", "melt")) for (edit in listOf(TransitionChange.Shape("eq", "none"), TransitionChange.Preset("custom"))) {
                studio.change(steadyPair, TransitionChange.Preset(preset))
                val before = look()
                studio.change(steadyPair, edit)
                val edited = look()
                assertEquals(before.fromSec, edited.fromSec, 0.0011, "$preset, $edit")
                assertEquals(before.toSec, edited.toSec, 0.0011, "$preset, $edit")
                assertEquals(before.bars, edited.bars, "$preset, $edit")
                assertNull(saved()!!.cuesOut)
                studio.change(steadyPair, TransitionChange.Reset)
            }
            // placed by the user: the next curve changed leaves it there
            assertNull(studio.place(steadyPair, 0.0, outgoing = true, bySec = -8.0, step = MoveStep.FREE))
            val placed = saved()!!.out!!.sec
            studio.change(steadyPair, TransitionChange.Shape("eq", "none"))
            assertEquals(placed, saved()!!.out!!.sec)
        }

    @Test
    fun aBuildUpThatGoesTakesItsDrawingAlongAndUndoBringsBothBack() =
        withSteadySongs(droppingSongs()) { studio ->
            fun saved() = ForkV2OverrideStore.get(steadyPair.from, steadyPair.to)
            for (change in listOf(TransitionChange.Bars(4), TransitionChange.BeatMatch("off"), TransitionChange.Unplace)) {
                studio.change(steadyPair, TransitionChange.Bars(8))
                studio.draw(steadyPair, DrawingChange.Start("volume"))
                assertNull(studio.draw(steadyPair, DrawingChange.Line("gain", true, listOf(0.0 to 1.0, 4.0 to 0.2, 8.0 to 0.0))))
                val drawn = assertNotNull(saved())
                assertTrue(ForkV2Cues.isRoll(drawn.cuesOut), "$change")
                studio.change(steadyPair, change)
                assertTrue(saved()?.cuesOut == null && saved()?.volume == null && saved()?.out == null, "$change")
                studio.draw(steadyPair, DrawingChange.Undo)
                assertEquals(drawn.volume, saved()?.volume, "$change")
                assertTrue(ForkV2Cues.isRoll(saved()!!.cuesOut), "$change")
                studio.change(steadyPair, TransitionChange.Reset)
                EditUndo.clear()
            }
        }

    @Test
    fun anImportedMixIsShownAsItPlays() =
        withSteadySongs { studio ->
            val file = mapOf("v" to 1.0, "preset" to "blend", "bars" to 8.0, "gridBpm" to 60.0)
            ForkV2OverrideStore.put(steadyPair.from, steadyPair.to, assertNotNull(ForkV2MixOverride.fromJson(file)))
            val shown = assertNotNull(studio.look(steadyPair, 0.0))
            assertEquals("sync", shown.beatMatch)
            assertEquals(16, shown.length, "8 bars at 60 BPM are 16 of this song's")
            assertEquals(16, shown.bars)
            studio.change(steadyPair, TransitionChange.Shape("fx", "none"))
            val edited = assertNotNull(studio.look(steadyPair, 0.0))
            assertEquals(listOf(16, 16), listOf(edited.length, edited.bars), "not counted twice")
            assertEquals(120.0, ForkV2OverrideStore.get(steadyPair.from, steadyPair.to)!!.gridBpm)
            studio.change(steadyPair, TransitionChange.BeatMatch("auto"))
            assertEquals("auto", assertNotNull(studio.look(steadyPair, 0.0)).beatMatch)
        }

    @Test
    fun aPlaceInSecondsAloneShowsNoBar() =
        withSteadySongs { studio ->
            val file = mapOf("v" to 1.0, "preset" to "blend", "bars" to 8.0, "window" to mapOf("out" to mapOf("sec" to 150.4), "in" to mapOf("sec" to 0.4)))
            ForkV2OverrideStore.put(steadyPair.from, steadyPair.to, assertNotNull(ForkV2MixOverride.fromJson(file)))
            val shown = assertNotNull(studio.look(steadyPair, 0.0)).overview
            assertEquals(listOf(null, null), listOf(shown.from.bar, shown.to.bar))
            assertEquals(2.0, shown.from.barSec, 1e-6)
        }

    @Test
    fun aSavedMixIsShownBeforeItsSongsAreAnalysed() {
        val unknown = SongPair(steadyPair.from, "eeeeeeeeeee")
        withSteadySongs { studio ->
            assertNull(studio.look(unknown, 0.0, 200.0))
            ForkV2OverrideStore.put(unknown.from, unknown.to, ForkV2MixOverride().apply { preset = "blend"; bars = 8 })
            try {
                val shown = assertNotNull(studio.look(unknown, 0.0, 200.0))
                assertEquals("blend", shown.preset)
                assertFalse(shown.overview.analysed)
                assertNull(studio.place(unknown, 0.0, outgoing = true, bySec = -2.0, step = MoveStep.BEATS))
                assertNull(ForkV2OverrideStore.get(unknown.from, unknown.to)!!.out, "nothing to move it by")
            } finally {
                ForkV2OverrideStore.reset(unknown.from, unknown.to)
            }
        }
    }

    @Test
    fun theMixThatPlaysIsShownAndNotAnEditMadeDuringIt() =
        withSteadySongs { studio ->
            val (from, to) = steadySongs
            val plays = ForkV2Automix.planBlend(steadyPair.from, steadyPair.to, from, to, from.durationSec, 0.0, null)
            ForkV2Playing.now = ForkV2Playing.Mix(steadyPair.from, steadyPair.to, plays, null).also { it.heard = true }
            try {
                studio.change(steadyPair, TransitionChange.Preset("none"))
                val shown = assertNotNull(studio.look(steadyPair, plays.plan.mixOutTrackTime + 1))
                assertEquals(plays.plan.durationSec, shown.seconds)
                assertEquals("none", shown.preset, "what was picked is for the next time")
                assertNull(studio.heardSec(steadyPair), "the player doesn't say")
                ForkV2Playing.now!!.second = { plays.mix.t0 + 7 }
                assertEquals(7.0, studio.heardSec(steadyPair)!!, 1e-9)
            } finally {
                ForkV2Playing.now = null
            }
        }

    @Test
    fun theMixMadeReadyIsShownUntilAnEditOutdatesIt() =
        withSteadySongs { studio ->
            val (from, to) = steadySongs
            // made with what was known then: another length than one planned now
            val plays = ForkV2Automix.planBlend(steadyPair.from, steadyPair.to, from, to, from.durationSec, 0.0, ForkV2MixOverride().apply { preset = "blend"; bars = 4 })
            ForkV2Playing.now = ForkV2Playing.Mix(steadyPair.from, steadyPair.to, plays, null)
            try {
                assertEquals(plays.plan.durationSec, assertNotNull(studio.look(steadyPair, 30.0)).seconds)
                val before = studio.changes.value
                ForkV2Playing.now = ForkV2Playing.Mix(steadyPair.from, steadyPair.to, plays, null)
                withTimeout(5_000) { studio.changes.first { it != before } } // the overview hears of another one
                studio.change(steadyPair, TransitionChange.Bars(8))
                assertEquals(8, assertNotNull(studio.look(steadyPair, 30.0)).bars, "the player is planning another")
            } finally {
                ForkV2Playing.now = null
            }
        }

    @Test
    fun aSongWithoutAnEndGridHasItsMainTempo() =
        withSteadySongs(steadySongs.also { (from, _) -> from.tailGrid = null }) { studio ->
            assertEquals(120.0, assertNotNull(studio.look(steadyPair, 0.0)).fromBpm, 0.01)
        }

    @Test
    fun aKeyHasItsPlaceOnTheWheel() {
        val keys = listOf("A minor" to "8A", "C major" to "8B", "F# minor" to "11A", "Bb major" to "6B", "D♭ major" to "3B", "C♯ minor" to "12A", "Cb major" to "1B", "b Minor" to "10A")
        for ((key, code) in keys) assertEquals(code, camelotOf(key), key)
        for (none in listOf(null, "", "H major", "C", "C dorian")) assertNull(camelotOf(none), "$none")
    }

    @Test
    fun aReasonNamesAutomixAndNoVersion() {
        assertEquals("tempos 37% apart (Automix stretches at most 12%)", told("tempos 37% apart (v2 stretches at most 12%)"))
        assertEquals("(an Automix loop mix stretches at most 8%)", told("(a v2 loop mix stretches at most 8%)"))
    }

    @Test
    fun twoQuickEditsAreBothKept() =
        withSteadySongs { studio ->
            hold = CompletableDeferred()
            val slow = launch { studio.change(steadyPair, TransitionChange.Preset("custom")) }
            delay(200)
            val quick = launch { studio.change(steadyPair, TransitionChange.Lock(true)) }
            delay(200)
            hold!!.complete(Unit)
            slow.join()
            quick.join()
            val saved = assertNotNull(ForkV2OverrideStore.get(steadyPair.from, steadyPair.to))
            assertEquals("custom", saved.preset)
            assertTrue(saved.lock == true)
        }

    @Test
    fun aPlannerThatFailsSaysSoAndChangesNothing() =
        withSteadySongs { studio ->
            ForkV2Automix.kickLock = { _, _, _, _ -> error("broken") }
            assertEquals("broken", assertFailsWith<IllegalStateException> { studio.look(steadyPair, 30.0) }.message)
            assertNull(studio.place(steadyPair, 30.0, outgoing = true, bySec = 0.01, step = MoveStep.NUDGE))
            assertNull(ForkV2OverrideStore.get(steadyPair.from, steadyPair.to))
            assertFalse(studio.preview(steadyPair) {})
            ForkV2Automix.kickLock = { _, _, _, _ -> throw CancellationException("stopped") }
            assertFailsWith<CancellationException> { studio.look(steadyPair, 30.0) }
        }

    /** Previews the steady pair with [decoder] in place of the player's, and says what became of it. */
    private fun withDecode(decoder: suspend (id: String, into: File) -> PcmFile?, block: suspend CoroutineScope.(studio: SavedTransitions, plays: () -> Int) -> Unit) {
        val analyses = steadySongs.let { mapOf(steadyPair.from to it.first, steadyPair.to to it.second) }
        var plays = 0
        val app =
            object : SavedTransitions.App {
                override suspend fun analysis(id: String): ForkV2Analysis? = analyses[id]

                override suspend fun decode(id: String, into: File): PcmFile? = decoder(id, into)

                override suspend fun play(file: File, speed: Double, startSec: Double, endSec: Double, at: (Double) -> Unit) {
                    plays++
                }
            }
        val job = Job()
        try {
            runBlocking { block(SavedTransitions(CoroutineScope(coroutineContext + job), MutableStateFlow(0), folder, app)) { plays } }
        } finally {
            job.cancel()
            folder.deleteRecursively()
        }
    }

    private fun silence(into: File, seconds: Int = 200): PcmFile {
        into.outputStream().use { out -> repeat(seconds) { out.write(ByteArray(rate * 4)) } }
        return PcmFile(into, rate)
    }

    @Test
    fun aPreviewDecodesBothSongsAtOnce() {
        val started = listOf(steadyPair.from, steadyPair.to).associateWith { CompletableDeferred<Unit>() }
        withDecode({ id, into ->
            started.getValue(id).complete(Unit)
            started.values.forEach { it.await() } // one after the other would wait here for ever
            silence(into)
        }) { studio, plays ->
            assertTrue(withTimeout(60_000) { studio.preview(steadyPair) {} })
            assertEquals(1, plays())
            assertEquals(emptyList(), folder.list()!!.toList())
        }
    }

    @Test
    fun aPreviewWithoutOneOfItsSongsLeavesNothing() {
        for (missing in listOf(steadyPair.from, steadyPair.to)) {
            withDecode({ id, into -> if (id == missing) null else silence(into, 1) }) { studio, plays ->
                assertFalse(studio.preview(steadyPair) {})
                assertEquals(0, plays())
                assertEquals(emptyList(), folder.list()!!.toList())
            }
        }
    }

    @Test
    fun aPreviewThatIsLeftLeavesNothing() {
        val ready = CompletableDeferred<Unit>()
        withDecode({ id, into ->
            if (id == steadyPair.to) CompletableDeferred<Unit>().await()
            silence(into, 1).also { ready.complete(Unit) }
        }) { studio, _ ->
            val preview = launch { studio.preview(steadyPair) {} }
            ready.await()
            delay(100)
            preview.cancelAndJoin()
            assertEquals(emptyList(), folder.list()!!.toList())
        }
    }

    @Test
    fun lyricsThatComeLaterSayWhyThereIsNoLoop() =
        withSteadySongs(droppingSongs(at = 0.0)) { studio ->
            studio.change(steadyPair, TransitionChange.Preset("blend"))
            suspend fun noLoop() = assertNotNull(studio.look(steadyPair, 0.0)).overview.noLoop
            try {
                assertNull(noLoop())
                val all = arrayOf(doubleArrayOf(0.0, 200.0))
                ForkV2Sung.remember(steadyPair.from, all, all)
                val why = assertNotNull(noLoop())
                ForkV2Sung.remember(steadyPair.from, all.copyOf(), all.copyOf())
                assertSame(why, noLoop(), "not searched again for the same words")
                ForkV2Sung.remember(steadyPair.from, null)
                assertNull(noLoop())
            } finally {
                ForkV2Sung.clear()
            }
        }

    @Test
    fun aTransitionIsShownChangedAndPlayed() {
        val analyses = loadModels().use { m -> SongAnalyzer(m.beats, m.vocals).let { s -> songs.mapValues { (id, song) -> s.analyse(id, song) } } }
        val job = Job()
        try {
            runBlocking {
                val studio = SavedTransitions(CoroutineScope(coroutineContext + job), MutableStateFlow(0), folder, App(analyses))
                suspend fun look() = assertNotNull(studio.look(pair, 30.0))
                assertNull(studio.look(SongPair(pair.from, "ccccccccccc"), 30.0))

                val auto = look()
                println("SHOWN ${auto.kind}, ${auto.bars} bars, ${auto.fromBpm} > ${auto.toBpm}, ${auto.seconds} s, ${auto.overview.warnings}")
                assertFalse(studio.isEdited(pair))
                assertEquals("auto", auto.preset)
                assertTrue(auto.curve("volume", true).let { it.first() > 0.9f && it.last() < it.first() })
                assertTrue(auto.curve("volume", false).let { it.first() < it.last() && it.last() > 0.9f })
                assertTrue(auto.overview.from.mid.max() > 0.5f && auto.overview.to.mid.max() > 0.5f, "without its bands a song shows its loudness")
                assertTrue(auto.overview.beats.isNotEmpty())

                for (style in TransitionPicture.PRESETS) {
                    studio.change(pair, TransitionChange.Preset(style))
                    val p = look()
                    println("STYLE $style: ${p.kind}, ${p.bars} bars, ${"%.1f".format(p.seconds)} s ${p.overview.warnings}")
                    assertEquals(style, p.preset)
                    assertTrue((p.overview.from.curves + p.overview.to.curves).all { c -> c.heights.all { it in 0f..1f } })
                }

                studio.change(pair, TransitionChange.Preset("blend"))
                studio.change(pair, TransitionChange.Bars(4))
                assertEquals(4, look().bars)
                studio.change(pair, TransitionChange.Shape("fx", "echo1OutEnd"))
                val custom = look()
                assertEquals("custom", custom.preset)
                assertEquals("echo1OutEnd", custom.shapes.single { it.lane == "fx" }.now)
                assertTrue(custom.shapes.all { it.now in it.names })

                // one bar earlier, then 10 ms
                assertNull(studio.place(pair, 30.0, outgoing = true, bySec = -2.0, step = MoveStep.BEATS))
                assertEquals(custom.fromSec - 2, look().fromSec, 0.05)
                val before = look().toSec
                assertNull(studio.place(pair, 30.0, outgoing = false, bySec = 0.01, step = MoveStep.NUDGE))
                assertEquals(before + 0.01, look().toSec, 0.0011)

                studio.change(pair, TransitionChange.Lock(true))
                val locked = look()
                assertTrue(locked.locked)
                // it marks the edit as one to keep, and an edit after it still counts
                studio.change(pair, TransitionChange.Bars(8))
                assertEquals(8, look().length)
                assertTrue(look().locked)
                studio.change(pair, TransitionChange.Bars(4))
                assertEquals(4, look().bars)

                assertTrue(studio.preview(pair) { played += it })
                assertTrue(abs(played.first() + 6) < 0.01 && played.last() > look().seconds)
                assertEquals(0, folder.listFiles()!!.size, "nothing left behind")

                studio.change(pair, TransitionChange.Reset)
                assertFalse(studio.isEdited(pair))
            }
        } finally {
            job.cancel()
            ForkV2OverrideStore.reset(pair.from, pair.to)
            folder.deleteRecursively()
        }
    }
}
