/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork.own

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.fork.SavedLyrics
import com.maxrave.domain.repository.LyricsCanvasRepository
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import java.lang.reflect.Proxy
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** When a mix is told that a song's lyrics have changed. */
class OwnLyricsRepositoryTest {
    private var stored: LyricsEntity? = null

    /** Saves as the real one does: a picked copy stays. */
    private val online =
        Proxy.newProxyInstance(LyricsCanvasRepository::class.java.classLoader, arrayOf(LyricsCanvasRepository::class.java)) { _, method, args ->
            when (method.name) {
                "getSavedLyrics" -> flowOf(stored)
                "insertLyrics" -> {
                    if (stored?.pickedFrom == null) stored = args[0] as LyricsEntity
                    Unit
                }
                "insertPickedLyrics" -> {
                    stored = args[0] as LyricsEntity
                    Unit
                }
                "clearPickedLyrics", "deleteLyrics" -> {
                    stored = null
                    Unit
                }
                else -> error("${method.name} was called")
            }
        } as LyricsCanvasRepository

    private val lyrics = OwnLyricsRepository(online) { null }

    private fun entity(words: String, pickedFrom: String? = null) =
        LyricsEntity("song", false, listOf(Line("2000", "1000", null, words)), "LINE_SYNCED", pickedFrom)

    private fun told(change: suspend () -> Unit): Int {
        val before = SavedLyrics.stampOf("song", "song") to SavedLyrics.changes.value
        runBlocking { change() }
        val times = SavedLyrics.changes.value - before.second
        assertEquals(times > 0, SavedLyrics.stampOf("song", "song") > before.first)
        return times
    }

    @AfterTest
    fun reset() {
        SavedLyrics.read = null
    }

    @Test
    fun theSameLyricsAreNewsOnce() {
        assertEquals(1, told { lyrics.insertLyrics(entity("one")) })
        assertEquals(0, told { lyrics.insertLyrics(entity("one")) })
        assertEquals(1, told { lyrics.insertLyrics(entity("two")) })
    }

    @Test
    fun aPickedCopyStaysUntilItIsLetGo() {
        assertEquals(1, told { lyrics.insertPickedLyrics(entity("picked", "lrclib")) })
        assertEquals(0, told { lyrics.insertLyrics(entity("one")) })
        assertEquals(1, told { lyrics.insertPickedLyrics(entity("picked", "lrclib")) })
        assertEquals(1, told { lyrics.clearPickedLyrics("song") })
    }

    @Test
    fun deletedLyricsAreNews() {
        assertEquals(1, told { lyrics.insertLyrics(entity("one")) })
        assertEquals(1, told { lyrics.deleteLyrics("song", emptyList()) })
    }
}
