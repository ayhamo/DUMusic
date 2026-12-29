/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.simpmusic.media_jvm.fork.analysis.MpvSongDecoder
import com.simpmusic.media_jvm.mpv.MpvPlayer
import com.sun.net.httpserver.HttpServer
import fork.analysis.OnnxModels
import fork.analysis.SongAnalyzer
import fork.automix.plan.ForkSongSpeed
import fork.automix.plan.ForkV2MixOverride
import fork.automix.plan.ForkV2Moves
import fork.automix.plan.ForkV2OverrideStore
import fork.automix.plan.ForkV2Planner
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.pow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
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
 * both songs a playlist speed, such as "1.03 0.97". `fork.mix.late` serves the next song's player nothing for that many
 * seconds after it is first heard in the mix; `fork.mix.stop` presses pause that many seconds after the same moment.
 * `fork.mix.match` picks a beat match (sync, glide or off), `fork.mix.level` both songs' level in dB, and `fork.mix.heard` a
 * style heard on the last two mixes, which Auto then avoids: after two filter mixes comes an echo out.
 * `fork.mix.from` starts the first song at that second instead of at 20 s.
 * `fork.mix.device` plays to that device of mpv instead of nowhere, for a recording: only ever a PulseAudio null sink.
 */
class MpvAutomixTest {
    private val folder = System.getProperty("fork.mix.test")?.let(::File)
    private val temporary by lazy { File(folder, "temporary") }
    private val songs = (System.getProperty("fork.mix.songs") ?: "a b").split(" ").associateWith { GenericMediaItem(it, null, GenericMediaMetadata.EMPTY) }

    private val fromId = songs.keys.first()
    private val toId = songs.keys.last()
    private val copyLaterSec = System.getProperty("fork.mix.copy")?.toDouble()

    private val speeds = System.getProperty("fork.mix.speeds")?.split(" ")?.map { it.toDouble() } ?: listOf(1.0, 1.0)

    private val lateSec = System.getProperty("fork.mix.late")?.toDouble()
    private val stopSec = System.getProperty("fork.mix.stop")?.toDouble()

    private val device = System.getProperty("fork.mix.device") ?: "null"
    private val fromSec = System.getProperty("fork.mix.from")?.toDouble() ?: 20.0

    /** Both songs' level under "Normalize volume". */
    private val levelDb = System.getProperty("fork.mix.level")?.toFloat() ?: -6f
    private val driver = device.substringBefore('/')

    /** [file] over http, held back until [lateSec] after the first request. */
    private fun late(file: File): Pair<HttpServer, String> {
        var from = 0L
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        server.createContext("/") { x ->
            synchronized(this) { if (from == 0L) from = System.nanoTime() + (lateSec!! * 1e9).toLong() }
            Thread.sleep(maxOf(0L, (from - System.nanoTime()) / 1_000_000))
            val start = x.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.substringBefore('-')?.toLong() ?: 0L
            x.responseHeaders.add("Accept-Ranges", "bytes")
            x.responseHeaders.add("Content-Range", "bytes $start-${file.length() - 1}/${file.length()}")
            x.sendResponseHeaders(206, file.length() - start)
            runCatching { x.responseBody.use { out -> file.inputStream().use { it.skip(start); it.copyTo(out) } } }
        }
        server.start()
        return server to "http://127.0.0.1:${server.address.port}/${file.name}"
    }

    private fun file(id: String) = File(folder, "$id.wav").absolutePath

    /** [fromId] as an addon has it. */
    private fun copy(laterSec: Double): ReadyCopy {
        val wav = AudioFormat("wav")
        val file = AddonCopy("x", "x", "x", "x", file("$fromId-copy"), emptyMap(), "", Transport.entries.first(), wav, null, null, null, false, true, "")
        return ReadyCopy(Song(fromId, fromId), file, laterSec, 0.0, wav, 0)
    }

    private fun open(file: String, startSec: Double, copy: ReadyCopy? = null, ofMix: Boolean = false): MpvPlayer {
        val p = checkNotNull(MpvPlayer.create())
        p.setAudioDevice(device)
        p.setFadeGain(0.0)
        if (!ofMix) p.setLoudnessGain(levelDb) // the mix has it in its file
        copy?.let(p::playCopy)
        p.loadFile(file, startPaused = true, startMs = (startSec * 1000).toLong())
        return p
    }

    private suspend fun ready(p: MpvPlayer) {
        while (p.length <= 0 || p.currentAudioOutputDriver() == null) delay(20)
        assertEquals("no sound may come out", driver, p.currentAudioOutputDriver())
    }

    @Test
    fun oneSongGoesIntoTheNext() {
        assumeTrue("no libmpv or no songs", folder != null && System.getProperty("mpv.bundled.path") != null)
        val service = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        val scope = CoroutineScope(SupervisorJob() + service)
        val style = System.getProperty("fork.mix.style")
        val match = System.getProperty("fork.mix.match")
        if (style != null || match != null) ForkV2OverrideStore.put(fromId, toId, ForkV2MixOverride().apply { preset = style; beatMatch = match })
        ForkV2Moves.clear()
        System.getProperty("fork.mix.heard")?.let { heard -> repeat(2) { ForkV2Moves.heard(ForkV2Planner.Plan().apply { this.style = heard }) } }
        if (speeds != listOf(1.0, 1.0)) {
            val saved = ForkV2OverrideStore.get(fromId, toId) ?: ForkV2MixOverride()
            ForkV2OverrideStore.put(fromId, toId, saved.apply { speedOut = speeds[0]; speedIn = speeds[1] })
            ForkSongSpeed.on = true
            ForkSongSpeed.playing(null, fromId, toId, null)
        }
        runBlocking {
            val analyses =
                OnnxModels(File(folder, "model_beat_this_final0_q8.onnx"), File(folder, "fireredvad_aed.onnx")).use { m ->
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
                        gain = { 10.0.pow(levelDb / 20.0) },
                        open = { f, at -> open(f.absolutePath, at, ofMix = true) },
                        temporary = temporary,
                        enter = {
                            scope.launch {
                                val entered = System.nanoTime()
                                var heard = ""
                                val slow = lateSec?.let { late(File(file(toId))) }
                                val next = open(slow?.second ?: file(toId), automix!!.incomingStartMs!! / 1000.0)
                                next.songSpeed = speeds[1].toFloat()
                                next.play()
                                val watch =
                                    launch {
                                        // what is heard: the mix, or the next song's own player once that is passed on
                                        var quiet = 0
                                        var last = 0.0
                                        while (isActive) {
                                            delay(50)
                                            val at = automix!!.player?.heardSecond ?: 0.0
                                            if (at == last || at == 0.0) quiet += 50
                                            last = at
                                            heard = "%.1f s without the mix, last at %.2f s".format(quiet / 1000.0, automix!!.incomingSec ?: 0.0)
                                        }
                                    }
                                val hand = launch { automix!!.handOver(next) }
                                stopSec?.let { delay((it * 1000).toLong()); hand.cancel() }
                                hand.join()
                                watch.cancel()
                                println("PC handed over ${"%.1f".format((System.nanoTime() - entered) / 1e9)} s after the entry; $heard; the song goes on at ${"%.2f".format(next.opensAtMs / 1000.0)} / ${"%.2f".format(next.heardSecond)} s")
                                assertNull("the mix still plays", automix!!.player)
                                next.setFadeGain(1.0)
                                over.complete(next)
                            }
                        },
                    )
                val first = copyLaterSec?.let { copy(it) }.let { open(it?.copy?.url ?: file(fromId), fromSec, it) }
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
                        automix.player?.currentAudioOutputDriver()?.let { assertEquals(driver, it) }
                        delay(100)
                    }
                }
                val next = over.await()
                ready(next)
                withTimeout(60_000) { while (next.heardSecond == 0.0) delay(20) }
                println("PC the next song itself is first heard at %.2f s".format(next.heardSecond))
                val at = next.heardSecond
                val started = System.nanoTime()
                delay(2000)
                val played = next.heardSecond - at
                println("PC the next song plays on: %.3f s in %.3f s".format(played, (System.nanoTime() - started) / 1e9))
                assertTrue(abs(played - (System.nanoTime() - started) / 1e9 * speeds[1]) < 0.1)
                first.release()
                next.release()
                automix.off() // the next song is kept decoded for the mix out of it
                delay(3000)
                assertEquals("nothing left behind", 0, temporary.listFiles().orEmpty().size)
            }
        }
        service.close()
    }
}
