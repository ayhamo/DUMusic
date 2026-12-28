/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import fork.analysis.apple.AppleSong
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.Collections
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test

class SongQueueTest {
    private val dir = Files.createTempDirectory("queue").toFile()

    private inner class Songs : SongSource {
        val asked: MutableList<String> = Collections.synchronizedList(ArrayList())
        val hold = CompletableDeferred<Unit>()

        override suspend fun decode(id: String, into: File): PcmFile? {
            asked += id
            if (id == "stuck") hold.await()
            if (id == "broken") return null
            val x = MadeSong(30.0, "drums", listOf(MadeSong.Part(0.5, 120.0))).render()
            val bytes = ByteBuffer.allocate(x.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (v in x) repeat(2) { bytes.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort()) }
            into.writeBytes(bytes.array())
            return PcmFile(into, 44_100)
        }

        override suspend fun apple(id: String, durationSec: Double): AppleSong? = null
    }

    private fun queue(songs: Songs) =
        SongQueue(AnalysisStore(File(dir, "kept")), ModelFiles(modelFolder()), songs, File(dir, "temporary"), ::println)

    /** The singing model changed after these: beats, bars and key stay as they were saved. */
    @Test
    fun onlyTheSingingIsLookedForAgain() =
        runBlocking {
            val kept = File(dir, "kept")
            val songs = Songs()
            val first = queue(songs)
            first.want(listOf("a"))
            until("analysed") { first.changes.value == 1 }
            val saved = first.get("a")!!.copy()
            saved.analysisVersion = SongAnalyzer.SINGER_BEFORE
            saved.keyName = "as it was"
            saved.vocals = ArrayList()
            AnalysisStore(kept).put("a", saved)

            val store = AnalysisStore(kept)
            assertNull(store.get("a"))
            assertTrue(!store.isGood("a") && store.withOldSinging("a") != null, "not used, and not thrown away")
            val again = SongQueue(AnalysisStore(kept), ModelFiles(modelFolder()), songs, File(dir, "temporary"), ::println)
            again.want(listOf("a"))
            until("sung again") { again.changes.value == 1 }
            val now = assertNotNull(AnalysisStore(kept).get("a"))
            assertEquals(listOf(SongAnalyzer.VERSION, "as it was"), listOf(now.analysisVersion, now.keyName))
            assertEquals(1, now.vocals.size)

            saved.analysisVersion = "simp.0"
            AnalysisStore(kept).put("a", saved)
            assertNull(AnalysisStore(kept).get("a"))
            assertTrue(kept.listFiles()!!.isEmpty(), "an older one is of no use")
            dir.deleteRecursively()
            Unit
        }

    private suspend fun until(what: String, met: () -> Boolean) = withTimeout(120_000) { while (!met()) kotlinx.coroutines.delay(20) }.also { println("QUEUE $what") }

    @Test
    fun nearestFirstAndWhatIsNoLongerWantedIsDropped() =
        runBlocking {
            val songs = Songs()
            val queue = queue(songs)
            queue.want(listOf("stuck", "a"))
            until("stuck is being decoded") { "stuck" in songs.asked }
            queue.want(listOf("broken", "a", "b/ö"))
            until("both analysed") { queue.changes.value == 2 }
            assertEquals(listOf("stuck", "broken", "a", "b/ö"), songs.asked.distinct())
            assertNull(queue.get("stuck"))
            assertNull(queue.get("broken"))
            val again = AnalysisStore(File(dir, "kept"))
            val saved = assertNotNull(again.get("b/ö"))
            assertEquals(120.0, saved.bpm, 0.3)
            assertEquals(1, saved.vocals.size)
            println("QUEUE one file: ${File(dir, "kept").listFiles()!!.map { it.length() }} bytes")
            assertTrue(File(dir, "temporary").listFiles()!!.isEmpty(), "no decoded song stays behind")
            dir.deleteRecursively()
            Unit
        }
}
