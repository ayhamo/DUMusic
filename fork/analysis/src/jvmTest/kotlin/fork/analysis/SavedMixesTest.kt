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

import fork.automix.plan.ForkV2OverrideStore
import java.io.File
import java.nio.file.Files
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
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

    @Test
    fun importsAsksBeforeReplacingAndExports() {
        val dir = Files.createTempDirectory("mixes").toFile()
        try {
            val saved = File(dir, "mixes.json")
            val first = SavedMixes(saved)
            assertNull(runBlocking { first.export { null } })
            val read = first.read(file(16))
            assertEquals(listOf(2, 0, 0), listOf(read.new, read.same, read.changes.size))
            assertEquals(1, read.notes.size)
            assertEquals(listOf(a, b, c), read.songs.map { it.videoId })
            first.save(read, replace = false)

            val again = SavedMixes(saved) // the app started anew
            val other = again.read(file(4))
            assertEquals(listOf(0, 1, 1), listOf(other.new, other.same, other.changes.size))
            again.save(other, replace = false)
            assertEquals(2, again.read(file(16)).same)
            again.save(other, replace = true)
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
