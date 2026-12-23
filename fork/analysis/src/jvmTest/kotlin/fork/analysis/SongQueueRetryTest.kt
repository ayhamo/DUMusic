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
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import org.junit.Test

/** What the queue does with songs that fail; needs no models. */
class SongQueueRetryTest {
    private val dir = Files.createTempDirectory("queue-retry").toFile()
    private val models = File(dir, "models")
    private val fetches = AtomicInteger()
    private val offline =
        OkHttpClient
            .Builder()
            .addInterceptor(
                Interceptor {
                    fetches.incrementAndGet()
                    throw IOException("offline")
                },
            ).build()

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
        SongQueue(AnalysisStore(File(dir, "kept")), ModelFiles(models, offline), songs, File(dir, "temporary"), ::println, retryMs = 30)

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
    fun modelsThatCannotBeFetchedAreNoSongsFault() =
        runBlocking {
            val songs = Songs { null }
            queue(songs).want(listOf("a"))
            until { fetches.get() > 3 }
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
