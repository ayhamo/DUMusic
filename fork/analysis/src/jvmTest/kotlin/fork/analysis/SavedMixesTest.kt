/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.SongPair
import fork.automix.plan.ForkV2OverrideStore
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test

class SavedMixesTest {
    private val a = "aaaaaaaaaaa"
    private val b = "bbbbbbbbbbb"
    private val c = "ccccccccccc"

    private fun file(bars: Int) =
        """{"format":"vivi-mix","version":1,"mixes":[
            {"from":{"videoId":"$a","title":"One"},"to":{"videoId":"$b"},"override":{"bars":$bars}},
            {"from":{"videoId":"$b"},"to":{"videoId":"$c"},"override":{"bars":8}},
            {"from":{"videoId":"$c"},"to":{"videoId":"$c"},"override":{"bars":8}}]}"""

    @After
    fun forget() = EditUndo.clear()

    @Test
    fun aFailedSaveIsToldAndTriedAgain() {
        val dir = Files.createTempDirectory("mixes").toFile()
        try {
            val folder = File(dir, "app").apply { writeText("a file where the folder belongs") }
            val saved = File(folder, "mixes.json")
            val mixes = SavedMixes(saved)
            assertFails { mixes.save(mixes.read(file(16)), replace = false) }

            folder.delete()
            // Nothing in the file is new any more, and it still has to reach the disk.
            mixes.save(mixes.read(file(16)), replace = false)
            assertEquals(2, SavedMixes(saved).read(file(16)).same)
            assertEquals(listOf("mixes.json"), folder.list()?.toList())
        } finally {
            ForkV2OverrideStore.reset(a, b)
            ForkV2OverrideStore.reset(b, c)
            dir.deleteRecursively()
        }
    }

    @Test
    fun aFileThatCannotBeReadIsLeftAlone() {
        val dir = Files.createTempDirectory("mixes").toFile()
        try {
            val saved = File(dir, "mixes.json").apply { writeText("""{"$a>$b":{"bars":1""") }
            val mixes = SavedMixes(saved)
            assertFails { mixes.save(mixes.read(file(16)), replace = true) }
            assertFails { runBlocking { mixes.export { null } } }
            assertEquals("""{"$a>$b":{"bars":1""", saved.readText())
            assertFalse(EditUndo.has(SongPair(a, b)))

            val unread = mixes.read(file(16))
            saved.writeText("""{"$a>$b":{"bars":4}}""") // put right by hand
            assertEquals(1, mixes.read(file(16)).changes.size)
            assertFails("it was compared with nothing") { mixes.save(unread, replace = false) }
            assertEquals(4, ForkV2OverrideStore.get(a, b)?.bars)
        } finally {
            ForkV2OverrideStore.reset(a, b)
            dir.deleteRecursively()
        }
    }

    @Test
    fun aMixWhoseTempoDoesNotFitIsTold() {
        fun file(bpm: Int) = """{"format":"vivi-mix","version":1,"mixes":[{"from":{"videoId":"$a","title":"One"},"to":{"videoId":"$b"},"override":{"bars":8,"gridBpm":$bpm}}]}"""
        val dir = Files.createTempDirectory("mixes").toFile()
        try {
            val mixes = SavedMixes(File(dir, "mixes.json")) { id -> 100.0.takeIf { id == a } }
            assertEquals(emptyList(), mixes.read(file(100)).notes)
            assertEquals(emptyList(), mixes.read(file(50)).notes)
            val note = mixes.read(file(130)).notes.single()
            assertTrue(note.startsWith("One > ") && "drawn at 130 BPM, this song reads 100 BPM" in note, note)
            assertEquals(emptyList(), SavedMixes(File(dir, "mixes.json")).read(file(130)).notes, "the song isn't analysed")
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun importsAsksBeforeReplacingAndExports() {
        val dir = Files.createTempDirectory("mixes").toFile()
        try {
            val saved = File(dir, "mixes.json")
            val first = SavedMixes(saved)
            assertNull(runBlocking { first.export { null } })
            val read = first.read(file(16))
            assertEquals(listOf(2, 0, 0), listOf(read.new, read.same, read.changes.size))
            // one left out, and two that don't say which tempo their beats go by
            assertEquals(3, read.notes.size)
            assertEquals(listOf(a, b, c), read.songs.map { it.videoId })
            first.save(read, replace = false)

            val again = SavedMixes(saved) // the app started anew
            val other = again.read(file(4))
            assertEquals(listOf(0, 1, 1), listOf(other.new, other.same, other.changes.size))
            again.save(other, replace = false)
            assertEquals(2, again.read(file(16)).same)
            val pair = SongPair(a, b)
            assertFalse(EditUndo.has(pair))
            again.save(other, replace = true)
            assertEquals(16, assertNotNull(EditUndo.take(pair)).before?.bars, "Undo brings back what was replaced")
            assertFalse(EditUndo.has(SongPair(b, c)), "it stayed the same")
            assertEquals(2, again.read(file(4)).same)

            val out = assertNotNull(runBlocking { again.export { if (it == a) "One" to "Someone" else null } })
            assertEquals("One", again.read(out).songs.first { it.videoId == a }.title)
            assertNotNull(again.read("{}").refused)
        } finally {
            // one store for the whole app, so for the other tests too
            ForkV2OverrideStore.reset(a, b)
            ForkV2OverrideStore.reset(b, c)
            dir.deleteRecursively()
        }
    }
}
