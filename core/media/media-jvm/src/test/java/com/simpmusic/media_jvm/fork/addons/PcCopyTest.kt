/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.simpmusic.media_jvm.fork.addons

import com.simpmusic.media_jvm.mpv.MpvLibrary
import com.simpmusic.media_jvm.mpv.MpvPlayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.asResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import okio.Source
import okio.Timeout
import okio.buffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.simpmusic.fork.addonplay.play.NotReached
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addonplay.play.Swap
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.AudioFormat
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.Transport
import org.simpmusic.fork.addons.fit.WindowFit
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URI
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Random
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** Made-up copies on made-up https hosts. What needs mpv is skipped where there is none, and never makes a sound. */
class PcCopyTest {
    private val asked = CopyOnWriteArrayList<Request>()
    private val files = HashMap<String, ByteArray>()

    /** How many more answers stop halfway, as from a server that stalls. */
    private var stalls = 0

    /** How many more requests are refused for no reason. */
    private var refusals = 0

    /** Every answer stops before its first byte. */
    private var dead = false

    private var offline = false

    private val net =
        Interceptor { chain ->
            if (offline) throw ConnectException()
            val request = chain.request()
            asked += request
            val body = files[request.url.encodedPath + (request.url.query?.let { "?$it" } ?: "")]
            val range = request.header("Range")?.removePrefix("bytes=")?.split('-')
            val from = range?.get(0)?.toInt() ?: 0
            val to = minOf(range?.getOrNull(1)?.toIntOrNull() ?: Int.MAX_VALUE, (body?.size ?: 0) - 1)
            val part = body?.copyOfRange(minOf(from, body.size), maxOf(minOf(from, body.size), to + 1)) ?: ByteArray(0)
            Response
                .Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .message("")
                .code(if (refusals-- > 0) 400 else if (body == null) 403 else if (range == null) 200 else 206)
                .header("Content-Length", part.size.toString())
                .header("Accept-Ranges", "bytes")
                .apply { if (range != null && body != null) header("Content-Range", "bytes $from-$to/${body.size}") }
                .body(if (dead || stalls-- > 0) half(part) else part.toResponseBody())
                .build()
        }

    private fun half(all: ByteArray): ResponseBody {
        val source =
            object : Source {
                private val data = Buffer().write(all, 0, if (dead) 0 else all.size / 2)

                override fun read(
                    sink: Buffer,
                    byteCount: Long,
                ): Long = if (data.size > 0) data.read(sink, byteCount) else throw SocketTimeoutException()

                override fun timeout() = Timeout.NONE

                override fun close() = Unit
            }
        return source.buffer().asResponseBody(null, all.size.toLong())
    }

    private fun copy(
        path: String,
        transport: Transport = Transport.FILE,
    ) = AddonCopy(
        "1", "One", "one.example", "a", "https://cdn.example$path", mapOf("X-Key" to "secret"), "UA", transport,
        AudioFormat("wav"), null, 120.0, null, cached = false, verified = true, why = "",
    )

    private fun ready(
        copy: AddonCopy,
        offsetSec: Double = 0.0,
    ) = ReadyCopy(Song("v", "T"), copy, offsetSec, 0.0, copy.format, 0)

    private fun relay(renew: suspend (ReadyCopy) -> Boolean = { false }) = CopyRelay(OkHttpClient.Builder().addInterceptor(net).build(), renew)

    private fun get(url: String): ByteArray = URI(url).toURL().readBytes()

    @Test
    fun `a file comes through whole, with the copy's own headers`() {
        files["/a"] = ByteArray(200_000) { it.toByte() }
        val link = relay().link(ready(copy("/a")))
        assertTrue(link.startsWith("http://127.0.0.1:") && "cdn" !in link)
        assertArrayEquals(files["/a"], get(link))
        assertEquals("secret", asked.last().header("X-Key"))
        assertEquals("UA", asked.last().header("User-Agent"))
        val wrongPath = link.replace(Regex("/[0-9a-f]{32}/"), "/${"0".repeat(32)}/")
        assertTrue(runCatching { get(wrongPath) }.isFailure)
    }

    @Test
    fun `comparisons don't push out the song that plays`() {
        files["/a"] = ByteArray(1000) { it.toByte() }
        val relay = relay()
        val playing = relay.link(ready(copy("/a")))
        repeat(100) { relay.link(copy("/a")) }
        assertArrayEquals(files["/a"], get(playing))
    }

    @Test
    fun `a server that stalls is asked for the rest`() {
        files["/a"] = ByteArray(400_000) { (it * 31 shr 3).toByte() }
        stalls = 3
        assertArrayEquals(files["/a"], get(relay().link(ready(copy("/a")))))
        assertEquals(4, asked.size)
        assertTrue(asked.drop(1).all { it.header("Range") != null && it.header("X-Key") == "secret" })
        dead = true
        asked.clear()
        assertTrue(runCatching { get(relay().link(ready(copy("/a")))) }.isFailure)
        assertEquals(4, asked.size)
    }

    @Test
    fun `looking around in a file asks its server only a few times`() {
        val all = ByteArray(20_000_000) { (it * 31 shr 3).toByte() }
        files["/a"] = all
        val link = relay().link(ready(copy("/a")))
        var low = 0
        var high = all.size
        while (high - low > 1000) {
            val at = (low + high) / 2
            val got = URI(link).toURL().openConnection().apply { setRequestProperty("Range", "bytes=$at-") }.getInputStream().use { it.readNBytes(4096) }
            assertArrayEquals(all.copyOfRange(at, at + 4096), got)
            if (at < 9_876_543) low = at else high = at
        }
        assertTrue("${asked.size} requests", asked.size <= 7)
        assertArrayEquals(all, get(link))
    }

    @Test
    fun `a refusal now and then is no reason to give up`() {
        files["/a"] = ByteArray(1000) { it.toByte() }
        refusals = 2
        assertArrayEquals(files["/a"], get(relay().link(ready(copy("/a")))))
    }

    @Test
    fun `a playlist's parts come under names of our own`() {
        files["/x/list"] = "#EXTM3U\n#EXT-X-MAP:URI=\"i\"\n#EXTINF:4,\np?sig=1\n#EXTINF:2,\n#EXT-X-BYTERANGE:3@2\nq\n#EXT-X-ENDLIST".toByteArray()
        files["/x/p?sig=1"] = byteArrayOf(7)
        files["/x/q"] = byteArrayOf(0, 1, 2, 3, 4, 5)
        val link = relay().link(ready(copy("/x/list", Transport.HLS)))
        val list = String(get(link))
        assertTrue(list, "sig" !in list && "#EXT-X-MAP:URI=\"0.mp4\"" in list && "1.mp4" in list && "2.mp4" in list)
        assertArrayEquals(byteArrayOf(7), get(link.replace("list.m3u8", "1.mp4")))
        assertArrayEquals(byteArrayOf(2, 3, 4), get(link.replace("list.m3u8", "2.mp4")))
    }

    @Test
    fun `a sound is read from the second asked for`() =
        runBlocking {
            assumeTrue(MpvLibrary.INSTANCE != null)
            files["/song"] = wav(song(0.0))
            files["/copy"] = wav(song(0.7))
            val relay = relay()
            val reader = PcSoundReader(relay) { relay.link(copy("/song")) }
            val ours = reader.copy(copy("/copy"), 40.0, WindowFit.WINDOW_SEC)!!
            assertEquals(listOf<Any?>("wav", 44_100, 16, 2), listOf(ours.codec, ours.sampleRate, ours.bitDepth, ours.channels))
            assertEquals(SECONDS.toDouble(), ours.durationSec!!, 0.1)
            val (from, length) = WindowFit.youtubePart(40.0)
            val theirs = reader.youtube("v", from, length)!!
            val match = WindowFit.match(theirs.mono, from, ours.mono, 40.0)
            assertNotNull(match)
            assertEquals(0.7, match!!.offsetSec, 0.001)
            assertNull(reader.copy(copy("/none"), 40.0, WindowFit.WINDOW_SEC))
        }

    @Test
    fun `a copy whose server has no connection isn't called unreadable`() =
        runBlocking<Unit> {
            assumeTrue(MpvLibrary.INSTANCE != null)
            offline = true
            val reader = PcSoundReader(relay()) { null }
            assertTrue(runCatching { reader.copy(copy("/a"), 40.0, WindowFit.WINDOW_SEC) }.exceptionOrNull() is NotReached)
        }

    @Test
    fun `sounds a killed app left are deleted`() {
        val old = File.createTempFile("simpmusic-fit", ".pcm").apply { setLastModified(System.currentTimeMillis() - 3_600_000) }
        val new = File.createTempFile("simpmusic-fit", ".pcm")
        try {
            PcSoundReader(relay()) { null }
            assertFalse(old.exists())
            assertTrue(new.exists())
        } finally {
            old.delete()
            new.delete()
        }
    }

    @Test
    fun `the copy takes over in step with the song`() =
        runBlocking {
            assumeTrue(MpvLibrary.INSTANCE != null)
            files["/song"] = wav(song(0.0))
            files["/copy"] = wav(song(0.7))
            val relay = relay()
            val from = silent()
            val to = silent()
            try {
                from.loadFile(relay.link(copy("/song")), startPaused = false, startMs = 10_000)
                delay(1500)
                assertEquals(11.3, from.time / 1000.0, 1.0)
                val target = ready(copy("/copy"), offsetSec = 0.7)
                to.playCopy(target)
                assertEquals(Swap.DONE, Blend(from, to, 1f) { true }.run(relay.link(target)))
                val off = (0 until 50).map { delay(10); to.heardSec!! - from.heardSec!! }.sorted()[25]
                println("in step to %.2f ms".format(off * 1000))
                assertEquals(0.0, off, 0.012)
                assertEquals(SECONDS - 0.7, to.length / 1000.0, 0.1)
            } finally {
                from.release()
                to.release()
            }
        }

    /** A player whose output counts time and plays to nowhere. */
    private fun silent(): MpvPlayer =
        MpvPlayer.create()!!.also { player ->
            MpvPlayer::class.java
                .getDeclaredMethod("setPropertyString", String::class.java, String::class.java)
                .apply { isAccessible = true }
                .invoke(player, "ao", "null")
        }

    /** A beat, noise hats and changing chords; the file holds [lateSec] of silence before it. */
    private fun song(lateSec: Double): FloatArray {
        val random = Random(5)
        val x = FloatArray(SECONDS * RATE)
        for (beat in 0 until SECONDS * 2) {
            val at = ((beat * 0.5 + lateSec) * RATE).toInt()
            val kick = 0.15 + 0.35 * random.nextDouble()
            val tone = 110 + 770 * random.nextDouble()
            for (i in 0 until minOf(RATE / 2, x.size - at)) {
                val t = i / RATE.toDouble()
                val noise = if (t > 0.25) exp(-30 * (t - 0.25)) * (2 * random.nextDouble() - 1) else 0.0
                x[at + i] += (kick * exp(-8 * t) * sin(2 * PI * 60 * t) + 0.08 * noise + 0.1 * sin(2 * PI * tone * t)).toFloat()
            }
        }
        return x
    }

    private fun wav(mono: FloatArray): ByteArray {
        val size = mono.size * 4
        val out = ByteBuffer.allocate(44 + size).order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + size).put("WAVEfmt ".toByteArray())
        out.putInt(16).putShort(1).putShort(2).putInt(RATE).putInt(RATE * 4).putShort(4).putShort(16)
        out.put("data".toByteArray()).putInt(size)
        mono.forEach { s ->
            val v = (s.coerceIn(-1f, 1f) * 32767).toInt().toShort()
            out.putShort(v).putShort(v)
        }
        return out.array()
    }

    private companion object {
        const val RATE = 44_100
        const val SECONDS = 120
    }
}
