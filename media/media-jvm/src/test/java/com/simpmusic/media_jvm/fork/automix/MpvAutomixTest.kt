package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.simpmusic.media_jvm.fork.analysis.MpvSongDecoder
import com.simpmusic.media_jvm.mpv.MpvPlayer
import fork.analysis.OnnxModels
import fork.analysis.SongAnalyzer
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
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * A whole mix with real players that send their sound nowhere. Needs libmpv (`mpv.bundled.path`) and a folder
 * (`fork.mix.test`) with a.wav and b.wav, 100 s or longer, and the two model files; skipped without them.
 * `fork.mix.style` picks a style, such as loop.
 */
class MpvAutomixTest {
    private val folder = System.getProperty("fork.mix.test")?.let(::File)
    private val temporary by lazy { File(folder, "temporary") }
    private val songs = listOf("a", "b").associateWith { GenericMediaItem(it, null, GenericMediaMetadata.EMPTY) }

    private fun file(id: String) = File(folder, "$id.wav").absolutePath

    private fun open(file: String, startSec: Double): MpvPlayer {
        val p = checkNotNull(MpvPlayer.create())
        p.setAudioDevice("null")
        p.setFadeGain(0.0)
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
        System.getProperty("fork.mix.style")?.let { style -> ForkV2OverrideStore.put("a", "b", ForkV2MixOverride().apply { preset = style }) }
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
                                val next = open(file("b"), automix!!.incomingStartMs!! / 1000.0)
                                next.play()
                                automix!!.handOver(next)
                                over.complete(next)
                            }
                        },
                    )
                val first = open(file("a"), 20.0)
                first.setFadeGain(1.0)
                ready(first)
                first.play()
                withTimeout(180_000) {
                    while (!over.isCompleted) {
                        if (!automix.mixing) automix.tick(first, songs.getValue("a"), songs.getValue("b"), plainSpeed = true)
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
                assertTrue(abs(played - (System.nanoTime() - started) / 1e9) < 0.1)
                first.release()
                next.release()
                delay(3000)
                assertEquals("nothing left behind", 0, temporary.listFiles().orEmpty().size)
            }
        }
        service.close()
    }
}
