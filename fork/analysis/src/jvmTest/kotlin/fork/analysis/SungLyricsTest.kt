/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package fork.analysis

import com.maxrave.domain.fork.SavedLine
import com.maxrave.domain.fork.SavedLyrics
import fork.automix.plan.ForkV2Sung
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.junit.Test

class SungLyricsTest {
    private val lines =
        listOf(
            SavedLine(100, null, "Artist - Title"),
            SavedLine(200, null, "Written by: Somebody"),
            SavedLine(10_000, 0, "one two"),
            SavedLine(14_000, 16_000, "<00:14.00> three <00:15.50> four"),
            SavedLine(20_000, 0, "<00:20.00> five"),
            SavedLine(30_000, null, "\u266a"),
        )

    @AfterTest
    fun tearDown() {
        SavedLyrics.read = null
        SavedLyrics.fetch = null
        ForkV2Sung.clear()
    }

    @Test
    fun savedLinesSayWhereASongIsSung() =
        runBlocking {
            SavedLyrics.read = { lines }
            SungLyrics.learn("a", "Title", "Artist")
            val spans = assertNotNull(ForkV2Sung.spansFor("a"))
            assertEquals(listOf(10.0, 14.0, 20.0), spans.map { it[0] })
            // two words of a line; the last word up to the line's end; a last word without one
            assertEquals(listOf(11.2, 16.3, 20.8), spans.map { Math.round(it[1] * 1000) / 1000.0 })
            assertEquals(3, ForkV2Sung.liveLoopSung("a", "b").out?.size)
            assertNull(ForkV2Sung.liveLoopSung("a", "b").`in`)
        }

    @Test
    fun theNextSongsLyricsAreThereBeforeItsMixIsPlanned() =
        runBlocking {
            var saved: List<SavedLine>? = null
            SavedLyrics.read = { saved }
            SavedLyrics.fetch = { _, _, _ -> saved = lines }
            SungLyrics.learn("a", "Title", "Artist")
            assertNull(ForkV2Sung.spansFor("a"), "not looked for when it isn't about to play")
            SungLyrics.learn("a", "Title", "Artist", fetch = true)
            assertEquals(3, ForkV2Sung.spansFor("a")?.size)
        }

    @Test
    fun withoutSyncedLyricsTheVoiceDecides() =
        runBlocking {
            SavedLyrics.read = { null }
            SungLyrics.learn("a", "", "")
            assertNull(ForkV2Sung.spansFor("a"))
            SavedLyrics.read = { error("broken") }
            SungLyrics.learn("a", "", "")
            assertNull(ForkV2Sung.spansFor("a"))
        }
}
