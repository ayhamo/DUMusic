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
package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.SubsonicServerTest
import org.simpmusic.fork.subsonic.error.SubsonicException
import org.simpmusic.fork.subsonic.lyrics.LyricLine
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LyricsApiTest : SubsonicServerTest() {
    @Test
    fun `lines, with the file's offset taken off`() {
        val lyrics = asked("getLyricsBySongId", "id" to "s1", "enhanced" to "true", answer = "lyrics_lines") {
            lyrics.lyrics("s1")
        }.single()
        assertTrue(lyrics.isMain && lyrics.synced)
        assertFalse(lyrics.isWordTimed)
        assertNull(lyrics.language)
        assertEquals(LyricLine(800, null, "Like the legend"), lyrics.lines.first())
        assertEquals(listOf(800L, 2800L, 4800L), lyrics.lines.map { it.startMs })
    }

    @Test
    fun `words, by singer, with the sung text first`() {
        server.answer("lyrics_words")
        val all = runBlocking { client.lyrics.lyrics("s1") }
        assertEquals(listOf("main", "translation"), all.map { it.kind })
        val (lead, backing) = all.first().lines.single().voices
        assertEquals(listOf("main" to "Fairuz", "bg" to null), listOf(lead, backing).map { it.role to it.name })
        assertEquals(listOf("يا", "عيوني"), lead.words.map { it.text })
        assertEquals(listOf(0..1, 3..7), lead.words.map { it.range })
        assertEquals(listOf(1000L to 1500L, 1500L to 2500L), lead.words.map { it.startMs to it.endMs })
        assertEquals("يا", backing.words.single().text)
    }

    @Test
    fun `a song without lyrics`() {
        server.answer("lyrics_none")
        assertEquals(emptyList(), runBlocking { client.lyrics.lyrics("s1") })
    }

    @Test
    fun `a server without the call`() {
        server.answer("ok")
        server.reply("404 page not found", status = 404)
        runBlocking { client.system.ping() }
        assertEquals("getLyricsBySongId", failure<SubsonicException.NotSupported> { client.lyrics.lyrics("s1") }.endpoint)
    }
}
