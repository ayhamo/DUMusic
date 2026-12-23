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
package com.maxrave.data.fork.own

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.searchResult.songs.Artist
import com.maxrave.domain.data.model.searchResult.songs.SongsResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class OwnHistoryTest {
    private class Memory : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())

        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences) = transform(data.value).also { data.value = it }
    }

    private var on = true
    private var found: List<SongsResult>? = listOf(hit("yt1"))
    private var time = 0L
    private val asked = mutableListOf<String>()
    private val reported = mutableListOf<String>()
    private val history = OwnHistory({ on }, { asked += it; found }, { reported += it }, Memory(), { time })

    private fun own(
        title: String = "Song",
        artists: List<String>? = listOf("Ann & Bob"),
        seconds: Int = 200,
    ) = SongEntity(
        videoId = "own:song:nd:1",
        artistName = artists,
        duration = "",
        durationSeconds = seconds,
        isAvailable = true,
        isExplicit = false,
        likeStatus = "INDIFFERENT",
        title = title,
        videoType = "",
        category = null,
        resultType = null,
    )

    private fun hit(
        id: String,
        title: String = "SONG!",
        artist: String = "bob",
        seconds: Int? = 204,
    ) = SongsResult(null, listOf(Artist(null, artist)), null, null, seconds, null, null, null, null, title, id, null, "")

    @Test
    fun `off means that YouTube hears nothing`(): Unit =
        runBlocking {
            on = false
            history.heard(own())
            assertEquals(emptyList(), asked + reported)
        }

    @Test
    fun `a play is reported by YouTube's id and looked up once by its name`(): Unit =
        runBlocking {
            history.heard(own())
            history.heard(own())
            assertEquals(listOf("Song Ann & Bob"), asked)
            assertEquals(listOf("yt1", "yt1"), reported)
        }

    @Test
    fun `no match is remembered for a week and a failed search not at all`(): Unit =
        runBlocking {
            found = null
            history.heard(own())
            found = emptyList()
            history.heard(own())
            found = listOf(hit("yt1"))
            history.heard(own())
            assertEquals(2 to 0, asked.size to reported.size)
            time += 8 * 24 * 3_600_000L
            history.heard(own())
            assertEquals(3 to 1, asked.size to reported.size)
        }

    @Test
    fun `only a sure match counts`() {
        assertEquals("b", sureMatch(own("Song (feat. Cy)"), listOf(hit("a", seconds = 206), hit("b", seconds = 195)))?.videoId)
        assertNull(sureMatch(own(), listOf(hit("live", "Song (Live)"), hit("cover", artist = "Eve"), hit("unknown", seconds = null))))
        assertNull(sureMatch(own(), listOf(hit("live", "Song (feat. Cy) [Live]"))))
        assertNull(sureMatch(own(seconds = 0), listOf(hit("a"))))
        assertNull(sureMatch(own(artists = null), listOf(hit("a"))))
        assertNull(sureMatch(own("ليل"), listOf(hit("a", "نهار"))))
        assertEquals("a", sureMatch(own("ليل"), listOf(hit("a", "ليل")))?.videoId)
    }
}
