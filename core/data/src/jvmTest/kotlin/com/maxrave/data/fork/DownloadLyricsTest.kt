/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import com.maxrave.domain.data.entities.LyricsEntity
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.lyrics.LyricsSource
import com.maxrave.domain.data.model.metadata.Line
import com.maxrave.domain.data.model.metadata.Lyrics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class DownloadLyricsTest {
    private fun lyrics(
        text: String,
        sync: String = "LINE_SYNCED",
    ) = Lyrics(lines = listOf(Line("0", "1000", null, text)), syncType = sync)

    private fun song(id: String) =
        SongEntity(
            videoId = id,
            duration = "3:00",
            durationSeconds = 180,
            isAvailable = true,
            isExplicit = false,
            likeStatus = "",
            title = id,
            videoType = "",
            category = null,
            resultType = null,
        )

    /** Adds [ids], then a last song whose turn means all of them are done. */
    private fun run(
        stored: MutableMap<String, LyricsEntity>,
        vararg ids: String,
        find: suspend (SongEntity) -> Lyrics?,
    ): List<String> =
        runBlocking {
            val asked = mutableListOf<String>()
            val done = CompletableDeferred<Unit>()
            val scope = CoroutineScope(Dispatchers.Default)
            val downloads =
                DownloadLyrics(
                    saved = {
                        if (it == "last") done.complete(Unit)
                        if (it == "last") LyricsEntity(it, false, lyrics("last").lines, null) else stored[it]
                    },
                    find = {
                        asked += it.videoId
                        find(it)
                    },
                    save = { stored[it.videoId] = it },
                    scope = scope,
                    pause = Duration.ZERO,
                )
            (ids.toList() + "last").forEach { downloads.add(song(it)) }
            withTimeout(10.seconds) { done.await() }
            scope.cancel()
            asked
        }

    @Test
    fun aDownloadGetsItsLyrics() {
        val stored = mutableMapOf<String, LyricsEntity>()
        assertEquals(listOf("a"), run(stored, "a") { lyrics("found") })
        assertEquals("found", stored["a"]?.lines?.single()?.words)
    }

    @Test
    fun savedLyricsStayAndNobodyIsAsked() {
        val stored = mutableMapOf("a" to LyricsEntity("a", false, lyrics("mine").lines, "LINE_SYNCED"))
        assertEquals(emptyList(), run(stored, "a") { lyrics("found") })
        assertEquals("mine", stored["a"]?.lines?.single()?.words)
    }

    @Test
    fun whatThePlayerSavedMeanwhileStays() {
        val stored = mutableMapOf<String, LyricsEntity>()
        run(stored, "a") {
            stored["a"] = LyricsEntity("a", false, lyrics("player").lines, "LINE_SYNCED")
            lyrics("found")
        }
        assertEquals("player", stored["a"]?.lines?.single()?.words)
    }

    @Test
    fun aSongThatFailsDoesNotStopTheNext() {
        val stored = mutableMapOf<String, LyricsEntity>()
        run(stored, "a", "b") { if (it.videoId == "a") error("no connection") else lyrics("found") }
        assertEquals(setOf("b"), stored.keys.toSet())
    }

    @Test
    fun sourcesAnswerInTheUsersOrder() =
        runBlocking {
            val answers =
                mapOf(
                    LyricsSource.LRCLIB to lyrics("line"),
                    LyricsSource.SIMPMUSIC to lyrics("plain", "UNSYNCED"),
                    LyricsSource.LRC_RED to lyrics("word", "RICH_SYNCED"),
                )
            val order = listOf(LyricsSource.YOUTUBE, LyricsSource.LRCLIB, LyricsSource.SIMPMUSIC, LyricsSource.LRC_RED)
            assertEquals("line", bestLyrics(order, false) { answers[it] }?.lines?.single()?.words)
            assertEquals("word", bestLyrics(order, true) { answers[it] }?.lines?.single()?.words)
            assertEquals("line", bestLyrics(order - LyricsSource.LRC_RED, true) { answers[it] }?.lines?.single()?.words)
            assertNull(bestLyrics(order, true) { null })
        }
}
