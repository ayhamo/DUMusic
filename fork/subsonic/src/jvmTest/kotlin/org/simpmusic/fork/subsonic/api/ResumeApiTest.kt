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

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.subsonic.SubsonicServerTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ResumeApiTest : SubsonicServerTest() {
    @Test
    fun playQueue() {
        val queue = assertNotNull(asked("getPlayQueue", answer = "play_queue") { resume.playQueue() })
        assertEquals(listOf("s1", "s2"), queue.songs.map { it.id })
        assertEquals("s2" to 61_500L, queue.current to queue.positionMs)
        assertEquals("SimpMusic", queue.changedBy)
    }

    @Test
    fun `no saved queue`() {
        server.answer("play_queue_empty")
        assertNull(runBlocking { client.resume.playQueue() })
    }

    @Test
    fun savePlayQueue() {
        asked("savePlayQueue", "id" to "s1", "id" to "s2", "current" to "s2", "position" to "5000") {
            resume.savePlayQueue(listOf("s1", "s2"), "s2", 5_000)
        }
        asked("savePlayQueue") { resume.savePlayQueue(emptyList()) }
    }

    @Test
    fun bookmarks() {
        val bookmark = asked("getBookmarks", answer = "bookmarks") { resume.bookmarks() }.single()
        assertEquals("s1" to 120_000L, bookmark.song.id to bookmark.positionMs)
    }

    @Test
    fun setBookmark() = asked("createBookmark", "id" to "s1", "position" to "9000") { resume.setBookmark("s1", 9_000) }

    @Test
    fun deleteBookmark() = asked("deleteBookmark", "id" to "s1") { resume.deleteBookmark("s1") }
}
