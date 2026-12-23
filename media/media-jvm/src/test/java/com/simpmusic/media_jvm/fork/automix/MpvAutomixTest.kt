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
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.simpmusic.media_jvm.fork.analysis.MpvSongDecoder
import com.simpmusic.media_jvm.mpv.MpvPlayer
import fork.analysis.OnnxModels
import fork.analysis.SongAnalyzer
import fork.automix.plan.ForkSongSpeed
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2OverrideStore
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.Transport

/**
 * A whole mix with real players that send their sound nowhere. Needs libmpv (`mpv.bundled.path`) and a folder
 * (`fork.mix.test`) with a.wav and b.wav, 100 s or longer, and the two model files; skipped without them.
 * `fork.mix.style` picks a style, such as loop; `fork.mix.songs` names two others than a and b. `fork.mix.copy` plays the
 * first song from an addon's copy, the file a-copy.wav, which starts that many seconds later. `fork.mix.speeds` gives
 * both songs a playlist speed, such as "1.03 0.97".
 */
class MpvAutomixTest {
    private val folder = System.getProperty("fork.mix.test")?.let(::File)
    private val temporary by lazy { File(folder, "temporary") }
    private val songs = (System.getProperty("fork.mix.songs") ?: "a b").split(" ").associateWith { GenericMediaItem(it, null, GenericMediaMetadata.EMPTY) }

    private val fromId = songs.keys.first()
    private val toId = songs.keys.last()
    private val copyLaterSec = System.getProperty("fork.mix.copy")?.toDouble()

    private val speeds = System.getProperty("fork.mix.speeds")?.split(" ")?.map { it.toDouble() } ?: listOf(1.0, 1.0)

    private fun file(id: String) = File(folder, "$id.wav").absolutePath

    /** [fromId] as an addon has it. */
    private fun copy(laterSec: Double): ReadyCopy {
        val wav = AudioFormat("wav")
        val file = AddonCopy("x", "x", "x", "x", file("$fromId-copy"), emptyMap(), "", Transport.entries.first(), wav, null, null, null, false, true, "")
        return ReadyCopy(Song(fromId, fromId), file, laterSec, 0.0, wav, 0)
    }

    private fun open(file: String, startSec: Double, copy: ReadyCopy? = null): MpvPlayer {
        val p = checkNotNull(MpvPlayer.create())
        p.setAudioDevice("null")
        p.setFadeGain(0.0)
        copy?.let(p::playCopy)
        p.loadFile(file, startPaused = true, startMs = (startSec * 1000).toLong())
        return p
    }

    private suspend fun ready(p: MpvPlayer) {
        while (p.length <= 0 || p.currentAudioOutputDriver() == null) delay(20)
        assertEquals("no sound may come out", "null", p.currentAudioOutputDriver())
    }

    @Test
    fun oneSongGoesIntoTheNext() {
        assumeTrue("no libmpv or no songs", folder != null && System.getProperty("mpv.bundled.path") != null)
        val service = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + service)
        System.getProperty("fork.mix.style")?.let { style -> ForkV2OverrideStore.put(fromId, toId, ForkV2MixOverride().apply { preset = style }) }
        if (speeds != listOf(1.0, 1.0)) {
            val saved = ForkV2OverrideStore.get(fromId, toId) ?: ForkV2MixOverride()
            ForkV2OverrideStore.put(fromId, toId, saved.apply { speedOut = speeds[0]; speedIn = speeds[1] })
            ForkSongSpeed.on = true
            ForkSongSpeed.playing(null, fromId, toId, null)
        }
        runBlocking {
            val analyses =
                OnnxModels(File(folder, "model_beat_this_final0_q8.onnx"), File(folder, "model_vocals_umxhq_int8.onnx")).use { m ->
                    songs.keys.associateWith { id ->
                        checkNotNull(MpvSongDecoder.decode(file(id), File(folder, "$id.pcm"))).use { SongAnalyzer(m.beats, m.vocals).analyse(id, it) }
                    }
                }
            println("PC analysed: ${analyses.values.map { "%.3f BPM from %.3f".format(it.bpm, it.firstDownbeatSec) }}")
            val over = CompletableDeferred<MpvPlayer>()
            withContext(service) {
                var automix: MpvAutomix? = null
                automix =
                    MpvAutomix(
                        scope = scope,
                        analysis = analyses::get,
                        analysed = { 1 },
                        decode = { item, into -> MpvSongDecoder.decode(file(item.mediaId), into) },
                        gain = { 0.5 },
                        open = { f, at -> open(f.absolutePath, at) },
                        temporary = temporary,
                        enter = {
                            scope.launch {
                                val next = open(file(toId), automix!!.incomingStartMs!! / 1000.0)
                                next.songSpeed = speeds[1].toFloat()
                                next.play()
                                automix!!.handOver(next)
                                over.complete(next)
                            }
                        },
                    )
                val first = copyLaterSec?.let { copy(it) }.let { open(it?.copy?.url ?: file(fromId), 20.0, it) }
                first.songSpeed = speeds[0].toFloat()
                first.setFadeGain(1.0)
                ready(first)
                first.play()
                val a = songs.getValue(fromId)
                val b = songs.getValue(toId)
                // while an addon's copy takes over nothing is planned, and a plan says when it needs the player
                assertFalse(automix.tick(first, a, b, plainSpeed = true, mayPlan = false))
                assertNull(automix.startsAtMs)
                assertTrue(automix.tick(first, a, b, plainSpeed = true))
                assertEquals(0L, automix.startsAtMs)
                withTimeout(180_000) {
                    while (!over.isCompleted) {
                        if (!automix.mixing) automix.tick(first, a, b, plainSpeed = true)
                        automix.player?.takeIf { !automix.mixing }?.let { assertTrue("its player opened before it said so", first.time + 100 >= automix.startsAtMs!!) }
                        automix.player?.currentAudioOutputDriver()?.let { assertEquals("null", it) }
                        delay(100)
                    }
                }
                val next = over.await()
                ready(next)
                val at = next.heardSecond
                val started = System.nanoTime()
                delay(2000)
                val played = next.heardSecond - at
                println("PC the next song plays on: %.3f s in %.3f s".format(played, (System.nanoTime() - started) / 1e9))
                assertTrue(abs(played - (System.nanoTime() - started) / 1e9 * speeds[1]) < 0.1)
                first.release()
                next.release()
                delay(3000)
                assertEquals("nothing left behind", 0, temporary.listFiles().orEmpty().size)
            }
        }
        service.close()
    }
}
