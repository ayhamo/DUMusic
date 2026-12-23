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

import com.maxrave.domain.fork.SongPair
import com.maxrave.domain.fork.TransitionChange
import com.maxrave.domain.fork.TransitionPicture
import fork.automix.plan.ForkV2Analysis
import fork.automix.plan.ForkV2Automix
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Transition
import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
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

    private inner class App(private val analyses: Map<String, ForkV2Analysis>) : SavedTransitions.App {
        override suspend fun analysis(id: String) = analyses[id]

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
     * A loop from our own beats, key and loudness. Only who sings is set by hand: Open-Unmix takes these made drums for a
     * voice about 30% of the time, as the rulebook's "no-voice" case notes too.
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

    private fun withSteadySongs(block: suspend (SavedTransitions) -> Unit) {
        val analyses = mapOf(steadyPair.from to steady(steadyPair.from, 200.0, 120.0), steadyPair.to to steady(steadyPair.to, 190.0, 122.0))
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

    @Test
    fun aMoveNearTheEndKeepsTheMixOut() =
        withSteadySongs { studio ->
            val auto = assertNotNull(studio.look(steadyPair, 0.0))
            assertTrue(assertNotNull(studio.look(steadyPair, 197.0)).fromSec > 200, "the playhead pushes the mix-out past the end")
            for (outgoing in listOf(false, true)) {
                assertTrue(studio.move(steadyPair, 197.0, outgoing, bySec = 0.01, exact = true))
                val saved = assertNotNull(ForkV2OverrideStore.get(steadyPair.from, steadyPair.to))
                assertEquals(auto.fromSec + if (outgoing) 0.01 else 0.0, saved.out!!.sec, 0.0011)
                assertEquals(auto.toSec + if (outgoing) 0.0 else 0.01, saved.`in`!!.sec, 0.0011)
                ForkV2OverrideStore.reset(steadyPair.from, steadyPair.to)
            }
        }

    @Test
    fun aPlannerThatFailsShowsNothing() =
        withSteadySongs { studio ->
            ForkV2Automix.kickLock = { _, _, _, _ -> error("broken") }
            assertNull(studio.look(steadyPair, 30.0))
            assertFalse(studio.move(steadyPair, 30.0, outgoing = true, bySec = 0.01, exact = true))
            assertFalse(studio.preview(steadyPair) {})
            ForkV2Automix.kickLock = { _, _, _, _ -> throw CancellationException("stopped") }
            assertFailsWith<CancellationException> { studio.look(steadyPair, 30.0) }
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
                println("SHOWN ${auto.kind}, ${auto.bars} bars, ${auto.fromBpm} > ${auto.toBpm}, ${auto.seconds} s, notes ${auto.notes}")
                assertFalse(auto.edited)
                assertEquals("auto", auto.preset)
                assertTrue(auto.from.volume.first() > 0.99f && auto.from.volume.last() == 0f)
                assertTrue(auto.to.volume.first() == 0f && auto.to.volume.last() > 0.99f)
                assertTrue(auto.from.sound.max() > 0.5f && auto.to.sound.max() > 0.5f)
                assertTrue(auto.barLines.isNotEmpty())

                for (style in TransitionPicture.PRESETS) {
                    studio.change(pair, TransitionChange.Preset(style))
                    val p = look()
                    println("STYLE $style: ${p.kind}, ${p.bars} bars, ${"%.1f".format(p.seconds)} s ${p.notes}")
                    assertEquals(style, p.preset)
                    assertTrue((p.from.volume + p.to.volume + p.from.bass + p.to.bass).all { it in 0f..1f })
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
                assertTrue(studio.move(pair, 30.0, outgoing = true, bySec = -2.0, exact = false))
                assertEquals(custom.fromSec - 2, look().fromSec, 0.05)
                val before = look().toSec
                assertTrue(studio.move(pair, 30.0, outgoing = false, bySec = 0.01, exact = true))
                assertEquals(before + 0.01, look().toSec, 0.0011)
                assertFalse(studio.move(pair, 30.0, outgoing = true, bySec = 500.0, exact = false))

                studio.change(pair, TransitionChange.Lock(true))
                val locked = look()
                assertTrue(locked.locked)
                studio.change(pair, TransitionChange.Bars(16))
                assertFalse(studio.move(pair, 30.0, outgoing = true, bySec = -2.0, exact = false))
                assertEquals(4, look().bars)

                assertTrue(studio.preview(pair) { played += it })
                assertTrue(abs(played.first() + 6) < 0.01 && played.last() > look().seconds)
                assertEquals(0, folder.listFiles()!!.size, "nothing left behind")

                studio.change(pair, TransitionChange.Reset)
                assertFalse(look().edited)
            }
        } finally {
            job.cancel()
            ForkV2OverrideStore.reset(pair.from, pair.to)
            folder.deleteRecursively()
        }
    }
}
