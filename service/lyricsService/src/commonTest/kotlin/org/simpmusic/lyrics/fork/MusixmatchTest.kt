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
package org.simpmusic.lyrics.fork

import org.simpmusic.lyrics.parser.toLyrics
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MusixmatchTest {
    private fun words(body: String) = parseMusixmatchWords(body).toLyrics("1", wordByWord = true).lyrics?.lines.orEmpty()

    @Test
    fun syllablesAreJoinedAndKeepTheTimeOfTheWord() {
        val line =
            words(
                """[{"ts":48.502,"te":50.813,"x":"I win by giving it time","l":[{"c":"I","o":0.0},{"c":" ","o":0.12},{"c":"win ","o":0.18},""" +
                    """{"c":"by ","o":0.87},{"c":"giv","o":1.08},{"c":"ing ","o":1.24},{"c":"it ","o":1.56},{"c":"time","o":1.82}]}]""",
            ).single()
        assertEquals("48502", line.startTimeMs)
        assertEquals("50813", line.endTimeMs)
        assertEquals("<00:48.50>I <00:48.68>win <00:49.37>by <00:49.58>giving <00:50.06>it <00:50.32>time", line.words)
    }

    @Test
    fun wordTimesNeverGoBackwards() {
        val line = parseMusixmatchWords("""[{"ts":10.0,"te":12.0,"l":[{"c":"one ","o":0.0},{"c":"two ","o":0.7},{"c":"three","o":0.65}]}]""").single()
        assertEquals(listOf(10_000L, 10_700L, 10_700L), line.pieces.map { it.startMs })
    }

    @Test
    fun aPauseEndsTheLineBeforeIt() {
        val lines = parseMusixmatchLines("""[{"text":"one","time":{"total":1.5}},{"text":"","time":{"total":4.0}},{"text":"two","time":{"total":9.0}}]""")
        assertEquals(listOf("one", "two"), lines.map { it.text })
        assertEquals(listOf(1_500L to 4_000L, 9_000L to 9_000L), lines.map { it.startMs to it.endMs })
    }

    @Test
    fun whatCannotBeReadIsEmpty() {
        assertEquals(emptyList(), parseMusixmatchWords("not json"))
        assertEquals(emptyList(), parseMusixmatchLines("{}"))
    }

    @Test
    fun theKeyIsReadFromThePagesScript() {
        val written = Base64.encode("a signing key".encodeToByteArray()).reversed()
        assertEquals("a signing key", signingKeyIn("""x=Buffer.from( "$written".split("").reverse().join(""),"base64")"""))
        assertNull(signingKeyIn("nothing here"))
    }
}
