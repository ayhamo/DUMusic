/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.lyrics.fork

import kotlinx.coroutines.runBlocking
import org.simpmusic.lyrics.parser.toLyrics
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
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

    /** Musixmatch with made-up answers: [token] and [search] are the status codes, null is no connection. */
    private class Fake(
        var token: Int? = 200,
        var search: Int? = 200,
    ) {
        val asked = mutableListOf<String>()
        var clock = 1_000_000L
        val musixmatch = Musixmatch({ url, _ -> answer(url.substringBefore('?').substringAfterLast('/')) }, { clock })

        private fun answer(what: String): String {
            asked += what
            return when (what) {
                "token.get" -> message(token, """{"user_token":"t"}""")
                "track.search" -> message(search, """{"track_list":[]}""")
                else -> ""
            }
        }

        private fun message(
            status: Int?,
            body: String,
        ): String {
            checkNotNull(status) { "no connection" }
            return """{"message":{"header":{"status_code":$status},"body":${if (status == 200) body else "[]"}}}"""
        }

        fun count(what: String) = asked.count { it == what }

        fun search() = runBlocking { musixmatch.search("a song", "somebody") }
    }

    @Test
    fun aRefusedSearchAsksForANewTokenOnlyEveryTenMinutes() {
        val fake = Fake(search = 401)
        repeat(2) { assertFailsWith<IllegalStateException> { fake.search() } }
        assertEquals(1, fake.count("token.get"))
        assertEquals(2, fake.count("track.search"))
        fake.clock += 600_000
        assertFailsWith<IllegalStateException> { fake.search() }
        assertEquals(2, fake.count("token.get"))
        fake.clock += 600_000
        fake.search = 200
        assertEquals(emptyList(), fake.search())
    }

    @Test
    fun aRefusedTokenIsNotAskedForByTheNextSong() {
        val fake = Fake(token = 401)
        repeat(2) { assertFailsWith<IllegalStateException> { fake.search() } }
        assertEquals(1, fake.count("token.get"))
        assertEquals(1, fake.count("search"))
        assertEquals(0, fake.count("track.search"))
    }

    @Test
    fun withoutAConnectionTheNextSongAsksForTheToken() {
        val fake = Fake(token = null)
        assertFailsWith<IllegalStateException> { fake.search() }
        fake.token = 200
        assertEquals(emptyList(), fake.search())
        assertEquals(2, fake.count("token.get"))
    }

    @Test
    fun oneTokenServesManySongs() {
        val fake = Fake()
        repeat(3) { assertEquals(emptyList(), fake.search()) }
        assertEquals(1, fake.count("token.get"))
        assertEquals(3, fake.count("track.search"))
    }
}
