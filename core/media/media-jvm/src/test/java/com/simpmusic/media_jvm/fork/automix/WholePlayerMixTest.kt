/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU Affero General Public License v3.0 (licenses/AGPL-3.0.txt). See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.automix

import com.maxrave.domain.data.player.GenericMediaItem
import com.maxrave.domain.data.player.GenericMediaMetadata
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.repository.StreamRepository
import com.simpmusic.media_jvm.download.getDownloadPath
import com.simpmusic.media_jvm.fork.addons.PcCopies
import com.simpmusic.media_jvm.mpv.MpvPlayer
import com.simpmusic.media_jvm.mpv.MpvPlayerAdapter
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.simpmusic.fork.addonplay.pcAddons

/**
 * One song into the next through the app's whole player, sent nowhere. Needs what [MpvAutomixTest] needs, and
 * `fork.mix.player`: `beat` for our mix, `auto` for SimpMusic's Auto crossfade, else a plain crossfade's milliseconds.
 * `fork.mix.from` is where the first song starts, `fork.mix.device` the mpv device: only ever a PulseAudio null sink.
 * `fork.mix.press`: `next`, `pause` or `seek` 0.2 s after the mix passed the sound on, while its player is still there.
 */
class WholePlayerMixTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val songs = System.getProperty("fork.mix.test")?.let(::File)
    private val kind = System.getProperty("fork.mix.player")
    private val device = System.getProperty("fork.mix.device") ?: "null"

    private inline fun <reified T> fake(crossinline answer: (String) -> Flow<*>): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            // (a suspending one says Object)
            check(method.returnType == Flow::class.java || method.returnType == Any::class.java) { "unexpected ${method.name}" }
            answer(method.name)
        } as T

    private fun MpvPlayerAdapter.field(name: String) = MpvPlayerAdapter::class.java.getDeclaredField(name).apply { isAccessible = true }

    /** Every open player has such a thread. */
    private fun players() = Thread.getAllStackTraces().keys.count { it.name == "Mpv-Event-Pump" }

    @Test
    fun oneSongGoesIntoTheNext() {
        assumeTrue("no libmpv, no songs or no player asked for", songs != null && kind != null && System.getProperty("mpv.bundled.path") != null)
        val home = System.getProperty("user.home")
        // the songs count as downloaded, so nothing is asked of YouTube
        System.setProperty("user.home", folder.root.path)
        val service = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
        try {
            val items =
                (System.getProperty("fork.mix.songs") ?: "a b").split(" ").map { name ->
                    val id = "made-song-$name"
                    File(songs, "$name.wav").copyTo(File(getDownloadPath(), "$id.wav"))
                    GenericMediaItem(id, null, GenericMediaMetadata.EMPTY)
                }
            val settings =
                fake<DataStoreManager> { name ->
                    when (name) {
                        "getCrossfadeEnabled" -> flowOf(DataStoreManager.TRUE)
                        "getCrossfadeDuration" -> flowOf(kind!!.toIntOrNull() ?: DataStoreManager.CROSSFADE_DURATION_AUTO)
                        "getAutomixV2" -> flowOf(kind == "beat")
                        "getAutomixAppleBeats" -> flowOf(false)
                        "getNormalizeVolume" -> flowOf(DataStoreManager.FALSE)
                        "getString" -> flowOf(null)
                        else -> emptyFlow<Any>()
                    }
                }
            val streams = fake<StreamRepository> { if (it == "getFormatFlow") flowOf(null) else emptyFlow<Any>() }
            runBlocking {
                withContext(service) {
                    val player = MpvPlayerAdapter(CoroutineScope(SupervisorJob() + service), settings, streams, PcCopies(pcAddons(folder.root), streams))
                    player.field("preferredAudioDevice").set(player, device)
                    fun playing() = player.field("currentPlayer").get(player) as MpvPlayer?
                    player.setMediaItem(items[0])
                    // the next song after it: setting the first clears the queue, and does so a moment later
                    withTimeout(20_000) { while ((playing()?.length ?: 0L) <= 0) delay(20) }
                    player.addMediaItem(items[1])
                    player.play()
                    player.seekTo(((System.getProperty("fork.mix.from")?.toDouble() ?: 20.0) * 1000).toLong())
                    val press = System.getProperty("fork.mix.press")
                    if (press != null) {
                        val second = player.field("secondaryPlayer")
                        val fade = MpvPlayer::class.java.getDeclaredField("fadePercent").apply { isAccessible = true }
                        withTimeout(200_000) { while (second.get(player)?.let(fade::getDouble) != 100.0) delay(2) }
                        delay(200)
                        println("PC pressed $press with ${players()} players")
                        when (press) {
                            "next" -> player.seekToNext()
                            "pause" -> player.pause()
                            else -> player.seekTo(40_000L)
                        }
                    }
                    withTimeout(200_000) {
                        while (player.currentMediaItem != items[1] || player.field("isCrossfading").getBoolean(player)) {
                            playing()?.currentAudioOutputDriver()?.let { assertEquals("no sound may come out", device.substringBefore('/'), it) }
                            delay(100)
                        }
                    }
                    println("PC the next song is the playing one, at ${playing()?.time} ms")
                    delay(5000)
                    println("PC ${players()} players are left")
                    if (press != null) assertEquals(1, players())
                    player.release()
                    delay(1000)
                }
            }
        } finally {
            System.setProperty("user.home", home)
            service.close()
        }
    }
}
