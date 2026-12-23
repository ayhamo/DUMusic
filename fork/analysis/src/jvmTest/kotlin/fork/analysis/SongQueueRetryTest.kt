/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.analysis.apple.AppleSong
import fork.automix.plan.ForkV2Analysis
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

/** What the queue does with songs that fail; needs no models. */
class SongQueueRetryTest {
    private val dir = Files.createTempDirectory("queue-retry").toFile()
    private val models = File(dir, "models")
    private val tries = AtomicInteger()
    private class Songs(val answer: () -> PcmFile?) : SongSource {
        val asked: MutableList<String> = Collections.synchronizedList(ArrayList())

        override suspend fun decode(id: String, into: File): PcmFile? {
            asked += id
            return answer()
        }

        override suspend fun apple(id: String, durationSec: Double): AppleSong? = null
    }

    @AfterTest
    fun clean() {
        dir.deleteRecursively()
    }

    /** Files of the models' size: enough for the queue to go on to the song. */
    private fun fakeModels() {
        models.mkdirs()
        for ((name, size) in listOf("model_beat_this_final0_q8.onnx" to 23_138_816L, "model_vocals_umxhq_int8.onnx" to 9_054_206L)) {
            RandomAccessFile(File(models, name), "rw").use { it.setLength(size) }
        }
    }

    private fun queue(songs: Songs) =
        SongQueue(AnalysisStore(File(dir, "kept")), ModelFiles(models) { tries.incrementAndGet(); throw IOException("no room") }, songs, File(dir, "temporary"), ::println, retryMs = 30)

    private suspend fun until(met: () -> Boolean) = withTimeout(20_000) { while (!met()) delay(10) }

    @Test
    fun aSongThatFailedIsTriedAgainWithoutBeingAskedForAgain() =
        runBlocking {
            fakeModels()
            val songs = Songs { null }
            queue(songs).want(listOf("a"))
            until { songs.asked.size == 3 }
            delay(300)
            assertEquals(listOf("a", "a", "a"), songs.asked.toList())
        }

    @Test
    fun modelsThatCannotBeWrittenAreNoSongsFault() =
        runBlocking {
            val songs = Songs { null }
            queue(songs).want(listOf("a"))
            until { tries.get() > 3 }
            assertEquals(emptyList(), songs.asked.toList())
            fakeModels()
            until { songs.asked.isNotEmpty() }
        }

    @Test
    fun aSongThatIsTooLongIsAskedForOnce() =
        runBlocking {
            fakeModels()
            val songs = Songs { throw SongTooLong() }
            val queue = queue(songs)
            queue.want(listOf("long"))
            until { songs.asked.isNotEmpty() }
            delay(300)
            queue.want(listOf("long", ""))
            delay(300)
            assertEquals(listOf("long"), songs.asked.toList())
        }

    @Test
    fun whatIsLeftBehindGoesAlsoInFolders() {
        val left = File(dir, "temporary/preview/preview.wav").apply { parentFile.mkdirs() }
        left.writeText("x")
        queue(Songs { null })
        assertFalse(left.exists())
    }

    @Test
    fun anAnalysisThatCannotBeKeptSaysSo() {
        val kept = File(dir, "kept")
        val store = AnalysisStore(kept)
        val a = ForkV2Analysis().apply { analysisVersion = SongAnalyzer.VERSION }
        // a folder with something in it where the file should go
        File(kept, "song.json.gz/x").mkdirs()
        assertFailsWith<IOException> { store.put("song", a) }
        assertNull(store.get("song"))
        store.put("other", a)
        assertTrue(File(kept, "other.json.gz").isFile)
    }
}
