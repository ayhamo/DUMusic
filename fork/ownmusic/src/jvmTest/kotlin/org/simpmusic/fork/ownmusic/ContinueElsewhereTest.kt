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
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.data.model.browse.album.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.simpmusic.fork.ownmusic.resume.ContinueElsewhere
import org.simpmusic.fork.ownmusic.resume.ContinueMemory
import org.simpmusic.fork.ownmusic.resume.Moment
import org.simpmusic.fork.ownmusic.resume.QueueNow
import org.simpmusic.fork.ownmusic.resume.QueuePlayer
import org.simpmusic.fork.ownmusic.resume.partFor
import org.simpmusic.fork.sources.MusicSource
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.ServerQueue
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.ItemKind
import org.simpmusic.fork.sources.model.SavedPlace
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ContinueElsewhereTest {
    private val file = File.createTempFile("continue", ".json").apply { delete() }
    private val scope = CoroutineScope(Dispatchers.Default + Job())
    private val on = MutableStateFlow(true)
    private val moments = MutableStateFlow(Moment(null, false))
    private var queue = QueueNow(emptyList(), 0, 0)
    private val replaced = CopyOnWriteArrayList<Triple<List<String>, Int, Long>>()
    private val saves = CopyOnWriteArrayList<Triple<List<String>, String, Long>>()

    @Volatile
    private var onServer: SavedPlace? = null

    @Volatile
    private var off = false

    @Volatile
    private var clock = 1_000_000_000L

    private val server = object : MusicSource by TestLibrary() {
        override val queue = object : ServerQueue {
            override suspend fun read() = if (off) throw SourceException(Problem.Unreachable, "Off") else onServer

            override suspend fun save(songs: List<SourceKey>, current: SourceKey, positionMs: Long) {
                if (off) throw SourceException(Problem.Unreachable, "Off")
                saves += Triple(songs.map { it.item }, current.item, positionMs)
                onServer = SavedPlace(songs.map { song(it.item) }, songs.indexOf(current), positionMs, clock)
            }
        }
    }
    private val player = object : QueuePlayer {
        override val moments = this@ContinueElsewhereTest.moments

        override suspend fun now() = queue

        override suspend fun replace(tracks: List<Track>, index: Int, positionMs: Long) {
            replaced += Triple(tracks.map { it.title }, index, positionMs)
        }
    }

    /** Waits a hundredth of the real time. */
    private fun device() =
        ContinueElsewhere(lazy { player }, on, { false }, ContinueMemory(file), scope, { clock }, { delay(it / 100) }) { listOf(server) }.apply { start() }

    private fun own(name: String) = key(ItemKind.Song, name).toString()

    private fun saved(vararg names: String, at: Int = 0, positionMs: Long = 5_000, ageMs: Long = 0) =
        SavedPlace(names.map { song(it) }, at, positionMs, clock - ageMs, "Phone")

    private suspend fun until(what: () -> Boolean) = withTimeout(5_000) { while (!what()) delay(5) }

    @AfterTest
    fun stop() {
        scope.cancel()
        file.delete()
    }

    @Test
    fun aServerGetsOnlyItsOwnSongs() {
        val all = QueueNow(listOf(own("a"), "youtubeid01", "own:song:other:x", own("b")), 0, 7_000)
        val part = assertNotNull(all.partFor(setOf("test")))
        assertEquals(listOf("a", "b") to 0, part.songs.map { it.item } to part.index)
        assertEquals(7_000, part.positionMs)
        // YouTube's plays: the next own song, from its beginning.
        val later = assertNotNull(all.copy(index = 1).partFor(setOf("test")))
        assertEquals("b" to 0L, later.current.item to later.positionMs)
        assertNull(QueueNow(listOf(own("a"), "youtubeid01"), 1, 0).partFor(setOf("test")))
        assertNull(all.partFor(emptySet()))
        assertNull(all.copy(index = 9).partFor(setOf("test")))
    }

    @Test
    fun savesWhilePlayingAndAtAPause() = runBlocking<Unit> {
        device()
        delay(60)
        assertEquals(0, saves.size)
        queue = QueueNow(listOf(own("a"), own("b")), 1, 9_000)
        moments.value = Moment(own("b"), true)
        until { saves.isNotEmpty() }
        assertEquals(Triple(listOf("a", "b"), "b", 9_000L), saves.first())
        queue = queue.copy(positionMs = 12_345)
        moments.value = Moment(own("b"), false)
        until { saves.last().third == 12_345L }
        // Then the other device's turn: nothing more is saved from here.
        val before = saves.size
        delay(700)
        assertEquals(before, saves.size)
    }

    @Test
    fun aDeviceThatPlayedNothingSavesNothing() = runBlocking<Unit> {
        queue = QueueNow(listOf(own("a")), 0, 0)
        device()
        moments.value = Moment(own("a"), false)
        delay(400)
        assertEquals(0, saves.size)
    }

    @Test
    fun offersTheOtherDevicesQueueAndPlaysItOnlyWhenTold() = runBlocking<Unit> {
        onServer = saved("a", "b", at = 1)
        val here = device()
        here.look()
        assertEquals("b", here.offer.value?.let { it.songs[it.index].title })
        assertEquals(0, replaced.size)
        here.accept()
        until { replaced.isNotEmpty() }
        assertEquals(Triple(listOf("a", "b"), 1, 5_000L), replaced.single())
        assertNull(here.offer.value)
    }

    @Test
    fun doesNotOfferItsOwnQueueAnOldOneOrOneRefused() = runBlocking<Unit> {
        val here = device()
        queue = QueueNow(listOf(own("a")), 0, 4_000)
        moments.value = Moment(own("a"), true)
        until { file.exists() }
        moments.value = Moment(own("a"), false)
        delay(100)
        here.look()
        assertNull(here.offer.value)

        clock += 100_000
        onServer = saved("x", "y", ageMs = 8L * 24 * 60 * 60 * 1000)
        here.look()
        assertNull(here.offer.value)

        clock += 100_000
        onServer = saved("x", "y")
        here.look()
        assertNotNull(here.offer.value)
        here.refuse()
        until { "\"own:song:test:x\"" in file.readText() }
        // The other device plays on; also after a restart.
        clock += 100_000
        onServer = saved("x", "y", at = 1, positionMs = 90_000)
        val again = device()
        again.look()
        assertNull(again.offer.value)
        clock += 100_000
        onServer = saved("p", "q")
        again.look()
        assertNotNull(again.offer.value)
    }

    @Test
    fun nothingWhenOffOrPlayingOrWithoutAServer() = runBlocking<Unit> {
        onServer = saved("a")
        on.value = false
        val here = device()
        here.look()
        assertNull(here.offer.value)
        on.value = true
        off = true
        here.look()
        assertNull(here.offer.value)
        off = false
        clock += 100_000
        moments.value = Moment("youtubeid01", true)
        delay(100)
        here.look()
        assertNull(here.offer.value)
        assertEquals(0, saves.size)
    }

    @Test
    fun aPauseIsSavedOnceTheServerAnswersAgain() = runBlocking<Unit> {
        off = true
        device()
        queue = QueueNow(listOf(own("a")), 0, 1_000)
        moments.value = Moment(own("a"), true)
        delay(100)
        moments.value = Moment(own("a"), false)
        delay(20)
        off = false
        until { saves.isNotEmpty() }
        assertEquals(1_000, saves.single().third)
    }
}
