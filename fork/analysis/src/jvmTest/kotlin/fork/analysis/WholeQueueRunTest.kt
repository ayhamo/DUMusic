/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.QueueAnalysis.State
import fork.analysis.apple.AppleSong
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.Collections
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

/** The analysis of the whole queue: which song is tried when. Needs no models, so every song fails in the end. */
class WholeQueueRunTest {
    private val dir = Files.createTempDirectory("whole-queue").toFile()
    private val models = File(dir, "models")
    private val store = AnalysisStore(File(dir, "kept"))
    private val mixing = MutableStateFlow(false)
    private val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
    private var decode: suspend (String, File) -> PcmFile? = { _, _ -> null }
    private lateinit var queue: SongQueue
    private val watch = AnalysisWatch(BandStore(File(dir, "bands"), ::println), store::isGood, 100) { if (!it) queue.analyseAll(emptyList()) }

    @AfterTest
    fun clean() {
        queue.analyseAll(emptyList())
        dir.deleteRecursively()
    }

    private fun begin(restMs: Long = 0, downloadMs: Long = 60_000, retryMs: Long = 60_000, withModels: Boolean = true) {
        if (withModels) {
            models.mkdirs()
            for ((name, size) in listOf("model_beat_this_final0_q8.onnx" to 23_138_816L, "fireredvad_aed.onnx" to 2_390_544L)) {
                RandomAccessFile(File(models, name), "rw").use { it.setLength(size) }
            }
        }
        val songs =
            object : SongSource {
                override suspend fun decode(id: String, into: File): PcmFile? {
                    asked += id
                    return this@WholeQueueRunTest.decode(id, into)
                }

                override suspend fun apple(id: String, durationSec: Double): AppleSong? = null
            }
        queue =
            SongQueue(
                store, ModelFiles(models) { throw IOException("no room") }, songs, File(dir, "temporary"), ::println,
                retryMs = retryMs, watch = watch, mixing = { mixing }, restMs = restMs, downloadMs = downloadMs,
            )
    }

    private fun analyse(vararg ids: String) {
        watch.analyseQueue(true)
        watch.read(ids.toList(), queue::analyseAll)
    }

    private suspend fun until(met: () -> Boolean) = withTimeout(20_000) { while (!met()) delay(5) }

    private suspend fun untilFinished() = until { watch.queue().state == State.FINISHED }

    @Test
    fun aSongIsTriedOnceInEachAnalysisOfTheQueue() =
        runBlocking {
            begin(retryMs = 1)
            analyse("a", "b")
            untilFinished()
            assertEquals(listOf("a", "b"), asked.toList())
            assertEquals(listOf(2, 2, 2), watch.queue().let { listOf(it.failed, it.done, it.all) })
            analyse("a", "b")
            untilFinished()
            assertEquals(listOf("a", "b", "a", "b"), asked.toList())
        }

    @Test
    fun aSongThatIsTooLongIsNotLoadedAgain() =
        runBlocking {
            decode = { _, _ -> throw SongTooLong() }
            begin()
            analyse("long")
            untilFinished()
            analyse("long", "other")
            untilFinished()
            assertEquals(listOf("long", "other"), asked.toList())
            assertEquals(2, watch.queue().tooLong)
        }

    @Test
    fun thereIsARestAfterADownload() =
        runBlocking {
            val at = Collections.synchronizedList(ArrayList<Long>())
            decode = { _, _ -> at += System.currentTimeMillis(); null }
            begin(restMs = 150)
            analyse("a", "b")
            untilFinished()
            assertTrue(at[1] - at[0] >= 140, "after ${at[1] - at[0]} ms")
        }

    @Test
    fun theQueueWaitsForAMixButTheNextSongDoesNot() =
        runBlocking {
            mixing.value = true
            begin()
            analyse("a")
            until { watch.queue().waiting }
            queue.want(listOf("next"))
            until { "next" in asked }
            assertEquals(listOf("next"), asked.toList())
            mixing.value = false
            untilFinished()
            assertEquals(listOf("next", "a"), asked.toList())
            assertEquals(false, watch.queue().waiting)
        }

    @Test
    fun aLoadedSongIsNotAnalysedDuringAMix() =
        runBlocking {
            decode = { _, into ->
                mixing.value = true
                into.writeBytes(ByteArray(44_100 * 4))
                PcmFile(into, 44_100)
            }
            begin()
            analyse("a")
            until { watch.queue().waiting }
            assertEquals(0, watch.queue().done)
            mixing.value = false
            untilFinished()
        }

    @Test
    fun aDownloadThatHangsCountsAsFailed() =
        runBlocking {
            decode = { id, _ -> if (id == "stuck") awaitCancellation() else null }
            begin(downloadMs = 30)
            analyse("stuck", "b")
            untilFinished()
            assertEquals(listOf("stuck", "b"), asked.toList())
            assertEquals(2, watch.queue().failed)
        }

    @Test
    fun aStopLetsTheSongFinish() =
        runBlocking {
            val hold = CompletableDeferred<Unit>()
            decode = { _, _ -> hold.await(); null }
            begin()
            analyse("a", "b")
            until { asked.isNotEmpty() }
            queue.want(emptyList()) // the queue going on doesn't end it either
            watch.analyseQueue(false)
            hold.complete(Unit)
            until { watch.queue().done == 1 }
            assertEquals(State.STOPPED, watch.queue().state)
            queue.want(listOf("c"))
            until { "c" in asked }
            assertEquals(listOf("a", "c"), asked.toList())
        }

    @Test
    fun aWantedSongGoesFirstAndTheOneItInterruptedIsDoneAfterwards() =
        runBlocking {
            val hold = CompletableDeferred<Unit>()
            decode = { id, _ -> if (id == "a") hold.await(); null }
            begin()
            analyse("a", "b")
            until { asked.isNotEmpty() }
            for (next in listOf("next", "skipped to")) {
                queue.want(listOf(next))
                until { next in asked }
            }
            assertEquals(listOf(0, 0), watch.queue().let { listOf(it.failed, it.done) }, "it wasn't tried yet")
            hold.complete(Unit)
            untilFinished()
            assertEquals(listOf("a", "next", "skipped to", "b"), asked.toList(), "and is loaded once")
            assertEquals(2, watch.queue().done)
        }

    private fun loadedDuringAMix() {
        decode = { id, into ->
            if (id == "a") {
                mixing.value = true
                into.writeBytes(ByteArray(44_100 * 4))
                PcmFile(into, 44_100)
            } else {
                null
            }
        }
        begin()
        analyse("a")
    }

    @Test
    fun aLoadedSongThatWaitsForAMixLetsAWantedOneThrough() =
        runBlocking {
            loadedDuringAMix()
            until { watch.queue().waiting }
            queue.want(listOf("next"))
            until { "next" in asked }
            assertEquals(0, watch.queue().done)
            mixing.value = false
            untilFinished()
            assertEquals(listOf("a", "next"), asked.toList())
        }

    @Test
    fun aSongThatWaitsForAMixGoesOnOnceItIsWanted() =
        runBlocking {
            loadedDuringAMix()
            until { watch.queue().waiting }
            queue.want(listOf("a"))
            untilFinished()
            assertEquals(true, mixing.value)
            assertEquals(listOf("a"), asked.toList())
        }

    @Test
    fun aStopEndsASongThatGaveWay() =
        runBlocking {
            val ended = CompletableDeferred<Unit>()
            val hold = CompletableDeferred<Unit>()
            decode = { id, _ ->
                when (id) {
                    "a" -> try { awaitCancellation() } finally { ended.complete(Unit) }
                    "next" -> hold.await()
                }
                null
            }
            begin()
            analyse("a", "b")
            until { asked.isNotEmpty() }
            queue.want(listOf("next"))
            until { "next" in asked }
            assertEquals(false, ended.isCompleted)
            watch.analyseQueue(false)
            withTimeout(20_000) { ended.await() }
            assertEquals(listOf(State.STOPPED, 0), watch.queue().let { listOf(it.state, it.done) })
            hold.complete(Unit)
            queue.want(listOf("c"))
            until { "c" in asked }
            assertEquals(listOf("a", "next", "c"), asked.toList())
        }

    @Test
    fun withoutTheModelsItEnds() =
        runBlocking {
            begin(withModels = false)
            analyse("a", "b", "c")
            untilFinished()
            assertEquals(3, watch.queue().failed)
            assertEquals(emptyList(), asked.toList())
        }
}
