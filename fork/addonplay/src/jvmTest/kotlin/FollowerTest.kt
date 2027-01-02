/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addonplay

import com.maxrave.domain.fork.KnownIsrcs
import com.maxrave.domain.fork.addons.AddonLimits
import com.maxrave.domain.fork.addons.ComingCopy
import com.maxrave.domain.fork.addons.QualityBadge
import com.maxrave.domain.fork.addons.SaveFailure
import com.maxrave.domain.fork.addons.SavingSong
import com.maxrave.domain.fork.addons.SongToSave
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import org.simpmusic.fork.addonplay.play.AddonFollower
import org.simpmusic.fork.addonplay.play.AddonPlayer
import org.simpmusic.fork.addonplay.play.CopyFinder
import org.simpmusic.fork.addonplay.play.NotReached
import org.simpmusic.fork.addonplay.play.Now
import org.simpmusic.fork.addonplay.play.PlayingChoice
import org.simpmusic.fork.addonplay.play.ReadyCopy
import org.simpmusic.fork.addonplay.play.Sound
import org.simpmusic.fork.addonplay.play.SoundReader
import org.simpmusic.fork.addonplay.play.Swap
import org.simpmusic.fork.addonplay.play.Track
import org.simpmusic.fork.addonplay.save.SongSaver
import org.simpmusic.fork.addonplay.store.AddonBook
import org.simpmusic.fork.addonplay.store.AddonFile
import org.simpmusic.fork.addonplay.store.LimitFile
import org.simpmusic.fork.addons.AddonCopy
import org.simpmusic.fork.addons.AddonResolver
import org.simpmusic.fork.addons.Song
import org.simpmusic.fork.addons.check.Decoders
import org.simpmusic.fork.addons.fit.WindowFit
import org.simpmusic.fork.sources.account.SecretCipher
import org.xml.sax.SAXException
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.util.Random
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class FollowerTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val net = MockAddons()
    private val scope = CoroutineScope(Dispatchers.Default)
    private var clock = 1_000_000L
    private val player = FakePlayer()
    private val reader = FakeReader()

    private val plainCipher = object : SecretCipher {
        override fun encrypt(plain: ByteArray) = plain

        override fun decrypt(encrypted: ByteArray) = encrypted
    }
    private val limits by lazy { LimitFile(File(folder.root, "limits.json"), scope) }
    private val resolver by lazy { AddonResolver(net.client, scope, limits, Decoders { true }) }
    private val book by lazy { AddonBook(AddonFile(File(folder.root, "addons.json"), plainCipher), limits, resolver, scope) }
    private val follower by lazy { AddonFollower(book, resolver, CopyFinder(resolver, reader) { clock }, player, scope) { clock } }

    private val first = Song("v1", "Blinding Lights", "The Weeknd", 200.0)
    private val second = Song("v2", "Save Your Tears", "The Weeknd", 200.0)

    @After
    fun close() = scope.cancel()

    private inner class FakePlayer : AddonPlayer {
        var track: Track? = null
        var following: Track? = null
        var source: ReadyCopy? = null
        var at = 10.0
        var stalled = false

        /** The PC player says nothing about a paused song. */
        var paused = false
        var answer = Swap.DONE
        val swaps = ArrayList<ReadyCopy?>()
        val reloadedNext = ArrayList<String>()
        var reloads = 0

        override suspend fun now() = track?.takeIf { !paused }?.let { Now(it, source, playing = true, stalled, at, 200.0, 200.0 - at) }

        override suspend fun next() = following

        override suspend fun swap(videoId: String, to: ReadyCopy?): Swap {
            swaps += to
            if (answer == Swap.DONE) source = to
            return answer
        }

        override suspend fun reloadNext(videoId: String) {
            reloadedNext += videoId
        }

        override suspend fun reload() {
            reloads++
            source = follower.readyFor(track!!.song.id)
        }
    }

    /** Every song is its own noise; a copy begins [shiftSec] later in its file. */
    private inner class FakeReader : SoundReader {
        var shiftSec = 0.4
        var copyIsAnother = false
        var broken = false

        /** How long an Atmos mix is. */
        var atmosSec = 200.0

        /** The addons whose server has no connection. */
        var notReached = emptySet<String>()

        /** What reading a copy throws. */
        var trouble: Exception? = null

        override suspend fun youtube(videoId: String, fromSec: Double, seconds: Double) = Sound(noise(1, fromSec, seconds))

        override suspend fun copy(copy: AddonCopy, fromSec: Double, seconds: Double): Sound? {
            trouble?.let { throw it }
            if (copy.addonName in notReached) throw NotReached()
            return when {
                broken -> null
                copy.format.atmos -> Sound(noise(1, fromSec - shiftSec - 0.03, seconds, mix = 3, volume = 0.25f), "eac3-joc", atmosSec, 48_000, 16, 2)
                else -> Sound(noise(if (copyIsAnother) 2 else 1, fromSec - shiftSec, seconds), copy.format.codec ?: "flac", 200.0, 44_100, 16, 2)
            }
        }

        /** @param mix the same instruments, but louder and quieter at other moments. */
        private fun noise(seed: Int, fromSec: Double, seconds: Double, mix: Int = seed, volume: Float = 1f): FloatArray {
            val from = Math.round(fromSec * WindowFit.RATE)
            var level = 0f
            return FloatArray((seconds * WindowFit.RATE).toInt()) { i ->
                val at = from + i
                if (i == 0 || at % 5512 == 0L) level = 0.05f + 0.2f * Random(mix * 7919L + Math.floorDiv(at, 5512L)).also { it.nextInt() }.nextFloat()
                // One value for each place in the song, whatever part is asked for.
                volume * level * (((at * 2654435761L + seed * 40503L xor (at shr 3) * 97531L) ushr 7 and 0xFFFF) / 32768f - 1f)
            }
        }
    }

    private fun flac(): ByteArray = ByteArrayOutputStream().also {
        DataOutputStream(it).apply {
            writeBytes("fLaC")
            writeInt(0x80000022.toInt())
            writeShort(4096)
            writeShort(4096)
            write(ByteArray(6))
            writeLong((44_100L shl 44) or (1L shl 41) or (15L shl 36) or (200L * 44_100))
            write(ByteArray(16 + 20_000_000))
        }
    }.toByteArray()

    private suspend fun addon(name: String) {
        net.json("$name.example/manifest.json", """{"id":"$name","name":"$name","version":"1","resources":["search","stream"]}""")
        net.on("$name.example/search") { request ->
            val song = if ("Tears" in request.url.toString()) second else first
            "application/json" to """{"tracks":[{"id":"$name-${song.id}","title":"${song.title}","artist":"${song.artist}","duration":200}]}""".toByteArray()
        }
        net.on("$name.example/stream/") { "application/json" to """{"url":"https://cdn.example/$name?sig=1","format":"flac"}""".toByteArray() }
        val file = flac()
        net.on("cdn.example/$name") { "audio/flac" to file }
        assertNull(book.add("https://$name.example"))
    }

    /** The addon has the song in Atmos and in stereo. */
    private suspend fun addonWithAtmos(name: String, atmosSec: Double = 200.0) {
        addon(name)
        net.on("$name.example/search") {
            "application/json" to """{"tracks":[
                {"id":"dolby","title":"${first.title}","artist":"${first.artist}","duration":$atmosSec,"atmos":true},
                {"id":"plain","title":"${first.title}","artist":"${first.artist}","duration":200}]}""".toByteArray()
        }
        net.json("$name.example/stream/dolby", """{"url":"https://cdn.example/dolby","codec":"eac3"}""")
        net.on("cdn.example/dolby") { "audio/mp4" to byteArrayOf(0, 0, 0, 16) + "ftypmp42".toByteArray() + ByteArray(8_000_000) }
    }

    /** The addon lists a lossy file before the lossless one. */
    private suspend fun addonWithLossyFirst(name: String) {
        addon(name)
        net.on("$name.example/search") {
            "application/json" to """{"tracks":[
                {"id":"lossy","title":"${first.title}","artist":"${first.artist}","duration":200},
                {"id":"best","title":"${first.title}","artist":"${first.artist}","duration":200}]}""".toByteArray()
        }
        net.json("$name.example/stream/lossy", """{"url":"https://cdn.example/lossy","codec":"mp3","format":"MP3 320 kbps"}""")
        net.on("cdn.example/lossy") { "audio/mpeg" to ByteArray(8_000_000) }
    }

    private fun urls(part: String) = net.asked.map { it.url.toString() }.filter { part in it }

    /** Looks at the player, as every second, for long enough that something would have happened. */
    private suspend fun follow() = repeat(300) {
        follower.tick(book.active.value.map { it.addon })
        delay(10)
    }

    /** The same until [done]. Placing an Atmos mix takes seconds on a busy PC. */
    private suspend fun follow(done: () -> Boolean) = withTimeout(60_000) {
        while (!done()) {
            follower.tick(book.active.value.map { it.addon })
            delay(10)
        }
    }

    @Test
    fun `it says what it does for the playing song's copy`() = runBlocking<Unit> {
        addon("one")
        val said = LinkedHashSet<ComingCopy.Step>()
        val steps = scope.launch { follower.quality.collect { it?.coming?.let { coming -> said += coming.step } } }
        player.track = Track(first, usable = true)
        follow { player.source != null }
        steps.cancel()
        assertTrue(ComingCopy.Step.SWITCHING in said, "$said")
        assertEquals(said.sorted(), said.toList(), "in their order")
        follow { follower.quality.value?.coming == null }
    }

    @Test
    fun `a copy ready for a paused song is only told while it can still take over`() = runBlocking<Unit> {
        addon("one")
        val addons = { book.active.value.map { it.addon } }
        player.track = Track(first, usable = true)
        player.answer = Swap.LATER
        follow { player.swaps.isNotEmpty() }
        player.paused = true
        follower.tick(addons())
        assertEquals(ComingCopy.Step.READY, follower.quality.value?.coming?.step)

        player.paused = false
        player.at = 180.0
        follower.tick(addons())
        player.paused = true
        follower.tick(addons())
        assertEquals("v1", follower.quality.value?.videoId)
        assertNull(follower.quality.value?.coming)
    }

    @Test
    fun `the playing song moves to its copy, on YouTube's clock`() = runBlocking<Unit> {
        addon("one")
        player.track = Track(first, usable = true)
        follow { player.source != null }
        val copy = assertNotNull(player.source)
        assertEquals(0.4, copy.offsetSec, 0.001)
        assertEquals(0.0, copy.gainDb, 0.2)
        follower.tick(book.active.value.map { it.addon })
        assertEquals(QualityBadge.LOSSLESS, follower.quality.value?.badge)
        assertEquals("one", follower.quality.value?.addonName)
        assertEquals(1, player.swaps.size)
    }

    /** The addon files the song under a title the matcher can't know, so only the code finds it. */
    private suspend fun addonWithCode(name: String, code: String) {
        addon(name)
        net.json("$name.example/search", """{"tracks":[{"id":"$name-x","title":"Something Else","artist":"Nobody","duration":200,"isrc":"$code"}]}""")
    }

    @Test
    fun `lyrics that come later tell the recording, and no addon is asked twice`() = runBlocking<Unit> {
        addonWithCode("one", "USUG11904206")
        val song = first.copy(id = "isrc-later")
        player.track = Track(song, usable = true)
        follow { net.count("/search") > 0 }
        repeat(30) {
            follower.tick(book.active.value.map { it.addon })
            delay(10)
        }
        assertNull(player.source)
        val searches = net.count("/search")

        KnownIsrcs.learn(song.id, "us-ug1-19-04206")
        follow { player.source != null }
        assertEquals("one-x", player.source?.copy?.rowId)
        assertEquals(searches, net.count("/search"))
    }

    @Test
    fun `the code of another recording changes nothing`() = runBlocking<Unit> {
        addonWithCode("one", "USUG11904206")
        KnownIsrcs.learn("isrc-other", "GBAYE0601498")
        player.track = Track(first.copy(id = "isrc-other"), usable = true)
        repeat(60) {
            follower.tick(book.active.value.map { it.addon })
            delay(10)
        }
        assertTrue(net.count("/search") > 0)
        assertNull(player.source)
        assertEquals(0, net.count("/stream/"))
    }

    @Test
    fun `another recording never plays and is asked for once`() = runBlocking<Unit> {
        addon("one")
        reader.copyIsAnother = true
        player.track = Track(first, usable = true)
        repeat(60) { follower.tick(book.active.value.map { it.addon }); delay(10) }
        assertTrue(player.swaps.isEmpty())
        assertEquals(1, net.count("/stream/"))
        assertNull(follower.quality.value?.badge)
    }

    @Test
    fun `a copy this device can't decode is left`() = runBlocking<Unit> {
        addon("one")
        reader.broken = true
        player.track = Track(first, usable = true)
        repeat(60) { follower.tick(book.active.value.map { it.addon }); delay(10) }
        assertTrue(player.swaps.isEmpty())
    }

    @Test
    fun `a copy without a connection makes way for another addon's and isn't refused for good`() = runBlocking<Unit> {
        addon("one")
        addon("two")
        reader.notReached = setOf("one", "two")
        player.track = Track(first, usable = true)
        follow { net.count("one.example/stream/") > 0 && net.count("two.example/stream/") > 0 }
        repeat(60) { follower.tick(book.active.value.map { it.addon }); delay(10) }
        assertTrue(player.swaps.isEmpty())

        reader.notReached = setOf("one")
        clock += 11 * 60_000
        follow { player.source != null }
        assertEquals("two", player.source?.copy?.addonName)
    }

    @Test
    fun `a song missed while the connection was lost is looked for again after a minute`() = runBlocking<Unit> {
        addon("one")
        var online = false
        net.on("one.example/search") {
            if (!online) throw IOException("lost")
            "application/json" to """{"tracks":[{"id":"a","title":"${first.title}","artist":"${first.artist}","duration":200}]}""".toByteArray()
        }
        player.track = Track(first, usable = true)
        follow { net.count("one.example/search") == 3 }
        delay(200)
        online = true
        clock += 50_000
        repeat(60) { follower.tick(book.active.value.map { it.addon }); delay(10) }
        assertNull(player.source)
        clock += 11_000
        follow { player.source != null }
    }

    @Test
    fun `no song begins from an addon that was switched off`() = runBlocking<Unit> {
        addon("one")
        player.track = Track(first, usable = true)
        follow { player.source != null }
        assertNotNull(follower.readyFor("v1"))
        val id = book.addons.value.single().id
        book.setEnabled(id, false)
        assertNull(follower.readyFor("v1"))
        book.setEnabled(id, true)
        assertNotNull(follower.readyFor("v1"))
        book.remove(id)
        assertNull(follower.readyFor("v1"))
    }

    @Test
    fun `the next song is only searched for until 25 s before it`() = runBlocking<Unit> {
        addon("one")
        player.track = Track(first, usable = true)
        player.following = Track(second, usable = true)
        follow { player.source != null && net.count("Tears") > 0 }
        delay(50)
        assertEquals(1, net.count("/stream/"))
        player.at = 176.0
        follow { player.reloadedNext.isNotEmpty() }
        assertEquals(listOf("v2"), player.reloadedNext.toList())
        assertEquals(2, net.count("/stream/"))
        assertEquals("v2", follower.readyFor("v2")?.song?.id)
        clock += 5 * 60_000
        assertNull(follower.readyFor("v2"))
    }

    @Test
    fun `downloads, own files and videos are left alone`() = runBlocking<Unit> {
        addon("one")
        val before = net.asked.size
        player.track = Track(first, usable = false)
        player.following = Track(second, usable = false)
        repeat(20) { follower.tick(book.active.value.map { it.addon }); delay(5) }
        assertEquals(before, net.asked.size)
        assertEquals(false, follower.quality.value?.changeable)
    }

    @Test
    fun `a copy that stalls or stops gives way to YouTube`() = runBlocking<Unit> {
        addon("one")
        player.track = Track(first, usable = true)
        follow { player.source != null }
        player.stalled = true
        repeat(7) { follower.tick(book.active.value.map { it.addon }) }
        assertEquals(1, player.reloads)
        assertNull(player.source)
        player.stalled = false
        val asked = net.count("/stream/")
        repeat(10) { follower.tick(book.active.value.map { it.addon }); delay(5) }
        assertEquals(asked, net.count("/stream/"))
        assertNull(player.source)
    }

    @Test
    fun `a swap that isn't possible yet is tried again, one that fails isn't`() = runBlocking<Unit> {
        addon("one")
        player.track = Track(first, usable = true)
        player.answer = Swap.LATER
        follow { player.swaps.size == 2 }
        assertSame(player.swaps[0], player.swaps[1])
        player.answer = Swap.FAILED
        repeat(20) { follower.tick(book.active.value.map { it.addon }); delay(5) }
        assertEquals(3, player.swaps.size)
    }

    @Test
    fun `the user's choice of source holds`() = runBlocking<Unit> {
        addon("one")
        addon("two")
        val choice = PlayingChoice(book, scope).apply { follow(follower, player) }
        player.track = Track(first, usable = true)
        follow { player.source != null }
        val (one, two) = book.addons.value.map { it.id }
        val other = if (player.source!!.copy.addonId == one) two else one

        choice.choose(other)
        follow { player.source?.copy?.addonId == other }
        assertEquals(other, player.source?.copy?.addonId)

        choice.choose(AddonBook.YOUTUBE)
        follow { player.source == null }
        assertNull(player.source)
        repeat(20) { follower.tick(book.active.value.map { it.addon }); delay(5) }
        assertNull(player.source)

        choice.upgrade()
        assertNull(choice.choice("v1"))
        follow { player.source != null }
        assertNotNull(player.source)
    }

    @Test
    fun `a source chosen while paused holds when the song goes on`() = runBlocking<Unit> {
        addon("one")
        val choice = PlayingChoice(book, scope).apply { follow(follower, player) }
        player.track = Track(first, usable = true)
        follow { player.source != null }

        player.paused = true
        choice.choose(AddonBook.YOUTUBE)
        assertEquals(AddonBook.YOUTUBE, choice.choice("v1"))
        player.paused = false
        follow { player.source == null }
        assertNull(player.source)

        player.paused = true
        choice.upgrade()
        assertNull(choice.choice("v1"))
        player.paused = false
        follow { player.source != null }
        assertNotNull(player.source)
    }

    @Test
    fun `an Atmos mix is placed by the stereo copy, and only wanted when switched on`() = runBlocking<Unit> {
        addonWithAtmos("one")
        player.track = Track(first, usable = true)
        follow { player.source != null }
        assertEquals("plain", player.source?.copy?.rowId)
        assertEquals(0, net.count("/stream/dolby"))

        book.setAtmos(true)
        PlayingChoice(book, scope).apply { follow(follower, player) }.upgrade()
        follow { player.source?.format?.atmos == true }
        val mix = assertNotNull(player.source)
        assertEquals("dolby", mix.copy.rowId)
        assertEquals(0.43, mix.offsetSec, 0.001)
        assertEquals(12.0, mix.gainDb, 1.5)
        follower.tick(book.active.value.map { it.addon })
        assertEquals(QualityBadge.ATMOS, follower.quality.value?.badge)

        book.setAtmos(false)
        follow { player.source?.format?.atmos != true }
        assertNull(player.source)
        follow { player.source != null }
        assertEquals("plain", player.source?.copy?.rowId)
    }

    @Test
    fun `with Atmos on, a stereo file is asked for as stereo`() = runBlocking<Unit> {
        addonWithAtmos("one")
        book.setAtmos(true)
        player.track = Track(first, usable = true)
        follow { player.source != null }
        assertEquals("dolby", player.source?.copy?.rowId)
        assertTrue(urls("/stream/dolby").single().contains("atmos=true"))
        assertTrue(urls("/stream/plain").single().contains("atmos=false"))
        // The stereo row comes from the search that found the mix.
        assertTrue(urls("one.example/search").single().contains("atmos=true"))
    }

    @Test
    fun `an Atmos mix too short from where the song begins leaves the stereo copy`() = runBlocking<Unit> {
        // 4.8 s short as a file, 5.2 s short once placed.
        addonWithAtmos("one", atmosSec = 195.2)
        reader.atmosSec = 195.2
        book.setAtmos(true)
        player.track = Track(first, usable = true)
        follow { player.source != null }
        val copy = assertNotNull(player.source)
        assertEquals("plain", copy.copy.rowId)
        assertEquals(0.4, copy.offsetSec, 0.001)
        assertEquals(1, net.count("/stream/dolby"))

        // A newer link for it is asked for as stereo too.
        assertTrue(follower.renew(copy))
        assertEquals(2, net.count("/stream/plain"))
        assertTrue(urls("/stream/plain").all { "atmos=false" in it })
    }

    @Test
    fun `a lossy copy is followed at once by one look for a lossless one`() = runBlocking<Unit> {
        addonWithLossyFirst("one")
        player.track = Track(first, usable = true)
        follow { player.swaps.size == 2 } // the clock stands still
        assertEquals(listOf("lossy", "best"), player.swaps.map { it?.copy?.rowId })
        repeat(30) { follower.tick(book.active.value.map { it.addon }); delay(10) }
        assertEquals(2, player.swaps.size)
        assertEquals(2, net.count("/stream/"))
        assertEquals(1, net.count("/search?"))
    }

    @Test
    fun `the look for a lossless copy waits for the addon's request limit`() = runBlocking<Unit> {
        addonWithLossyFirst("one")
        net.json("one.example/manifest.json", """{"id":"one","name":"one","resources":["search","stream"],"limits":{"streamsPerMinute":1}}""")
        player.track = Track(first, usable = true)
        follow { player.source != null }
        repeat(60) { follower.tick(book.active.value.map { it.addon }); delay(10) }
        assertEquals("lossy", player.source?.copy?.rowId)
        assertEquals(1, net.count("/stream/"))

        book.setLimits(book.addons.value.single().id, AddonLimits.NONE)
        follow {
            clock += 1000
            player.source?.copy?.rowId == "best"
        }
        assertEquals(2, net.count("/stream/"))
    }

    @Test
    fun `a song is saved as a tagged file, on mobile data only when asked twice`() = runBlocking<Unit> {
        addon("one")
        val target = folder.newFolder("Downloads")
        var metered = true
        val saver = SongSaver(book, { CopyFinder(resolver, reader) { clock } }, { net.client }, net.client, File(folder.root, "work"), { metered }, scope)
        val song = SongToSave("v1", first.title, listOf(first.artist), "After Hours", 200.0, "https://covers.example/x=w60-h60-l90", null, target.path)
        net.on("covers.example/x=w1000-h1000") { "image/jpeg" to byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2) }

        saver.save(song)
        assertEquals(SavingSong.AskMobileData("v1"), saver.state.value)
        assertEquals(0, net.count("/stream/"))
        saver.save(song)
        withTimeout(20_000) { saver.state.first { it is SavingSong.Done || it is SavingSong.Failed } }
        assertEquals(SavingSong.Done("v1", "The Weeknd - Blinding Lights.flac"), saver.state.value)
        val saved = target.listFiles()!!.single().readBytes()
        assertTrue("ALBUM=After Hours" in String(saved, 0, 1000) && "image/jpeg" in String(saved, 0, 1000))
        assertTrue(!File(folder.root, "work").exists())

        // A save tells how it went a moment before it ends, and none begins before that.
        suspend fun again() = withTimeout(20_000) {
            val last = saver.state.value
            while (saver.state.value == last) {
                saver.save(song)
                delay(5)
            }
            saver.state.first { it is SavingSong.Done || it is SavingSong.Failed }
        }
        metered = false
        again()
        assertEquals(setOf("The Weeknd - Blinding Lights.flac", "The Weeknd - Blinding Lights (2).flac"), target.list()!!.toSet())

        reader.copyIsAnother = true
        again()
        assertEquals(SavingSong.Failed("v1", SaveFailure.NO_LOSSLESS_COPY), saver.state.value)
        assertEquals(2, target.list()!!.size)
    }

    @Test
    fun `a search that breaks ends alone, and isn't repeated at once`() = runBlocking<Unit> {
        addon("one")
        reader.trouble = IOException("the disk is full")
        player.track = Track(first, usable = true)
        repeat(60) { follower.tick(book.active.value.map { it.addon }); delay(10) }
        assertTrue(scope.isActive)
        assertEquals(1, net.count("/stream/"))

        reader.trouble = null
        clock += 11 * 60_000
        follow { player.source != null }
        assertNotNull(player.source)
    }

    @Test
    fun `whatever goes wrong while saving is told, and is told right`() = runBlocking<Unit> {
        addon("one")
        val work = folder.newFolder("work").apply { File(this, "raw").writeText("from a killed app") }
        val saver = SongSaver(book, { CopyFinder(resolver, reader) { clock } }, { net.client }, net.client, work, { false }, scope)
        withTimeout(5000) { while (work.exists()) delay(5) }

        suspend fun save(folder: File): SaveFailure {
            delay(100) // the last one says how it went a moment before it ends
            saver.save(SongToSave("v1", first.title, listOf(first.artist), null, 200.0, null, null, folder.path))
            return withTimeout(20_000) { saver.state.first { it is SavingSong.Failed } as SavingSong.Failed }.why
        }

        // Neither an IOException nor a RuntimeException.
        reader.trouble = SAXException("not XML")
        save(folder.newFolder("a"))
        assertTrue(scope.isActive)

        reader.trouble = null
        assertEquals(SaveFailure.DISK, save(folder.newFile("no-folder")))

        // The head was checked; the whole file is another one.
        val good = flac()
        net.on("cdn.example/one") { "audio/flac" to if (it.header("Range") != null) good else ByteArray(500) }
        assertEquals(SaveFailure.NO_LOSSLESS_COPY, save(folder.newFolder("b")))
        assertTrue(File(folder.root, "b").list()!!.isEmpty())
    }

    @Test
    fun `asking again keeps the same file playing without a swap`() = runBlocking<Unit> {
        addon("one")
        player.track = Track(first, usable = true)
        follow { player.source != null }
        val before = player.source
        val opened = net.count("/stream/")
        PlayingChoice(book, scope).apply { follow(follower, player) }.upgrade()
        follow { net.count("/stream/") > opened && follower.readyFor("v1") === before }
        assertEquals(opened + 1, net.count("/stream/"))
        assertSame(before, player.source)
        assertEquals(1, player.swaps.size)
    }

    @Test
    fun `YouTube's bitrate is asked when a search starts, and not at every look`() = runBlocking<Unit> {
        addon("one")
        val playing = AtomicInteger()
        val next = AtomicInteger()
        player.track = Track(first, usable = true) { playing.incrementAndGet(); 128 }
        player.following = Track(second, usable = true) { next.incrementAndGet(); 128 }
        follow { player.source != null && net.count("Tears") > 0 }
        repeat(30) { follower.tick(book.active.value.map { it.addon }); delay(5) }
        assertEquals(1, playing.get())
        assertEquals(1, next.get())

        player.paused = true
        repeat(10) { follower.tick(book.active.value.map { it.addon }); delay(5) }
        assertEquals(1, playing.get())
        assertEquals(1, next.get())
    }

    @Test
    fun `a copy hardly over YouTube's bitrate is passed over`() = runBlocking<Unit> {
        addonWithLossyFirst("one")
        player.track = Track(first, usable = true) { 256 }
        follow { player.source != null }
        assertEquals(listOf("best"), player.swaps.map { it?.copy?.rowId })
    }

    @Test
    fun `an old link is renewed only for the same file`() = runBlocking<Unit> {
        addon("one")
        player.track = Track(first, usable = true)
        follow { player.source != null }
        val copy = player.source!!
        net.json("one.example/stream/", """{"url":"https://cdn.example/one?sig=2","format":"flac"}""")
        assertTrue(follower.renew(copy))
        assertTrue(copy.copy.url.endsWith("sig=2"))
    }
}
