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
package org.simpmusic.fork.spotifyapp

import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.SongMatch
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.model.SpotifySong
import org.simpmusic.fork.spotify.model.YouTubeArtist
import org.simpmusic.fork.spotify.model.YouTubeSong
import org.simpmusic.fork.spotifyapp.store.Notes
import org.simpmusic.fork.spotifyapp.store.SavedMatches
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase
import kotlinx.serialization.builtins.serializer
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull

class MatchesTest {
    private val song = YouTubeSong("v", "Alpha", listOf(YouTubeArtist("Artist", "c")), 200_000, "album", "Album", "https://image", explicit = true)

    @Test
    fun `matches survive the app and are found by certainty`() = withDatabase { database, folder ->
        assertFalse(database.exists)
        val sure = SongMatch("k'1", "Alpha", listOf("Artist"), certainty = Certainty.Sure, song = song, candidates = listOf(song))
        val pending = SongMatch("k2", "Beta", listOf("Artist"))
        SavedMatches(database).put(listOf(sure, pending))
        SavedMatches(database).put(listOf(pending.copy(certainty = Certainty.None)))
        database.close()

        val again = SpotifyDatabase(File(folder, "spotify.db"))
        val store = SavedMatches(again)
        assertEquals(setOf(sure, pending.copy(certainty = Certainty.None)), store.get(listOf("k'1", "k2", "other")).toSet())
        assertEquals(listOf(sure), store.withCertainty(Certainty.Sure))
        assertEquals(emptyList(), store.get(emptyList()))
        again.close()
    }

    @Test
    fun `a correction holds`() = withDatabase { database, _ ->
        val matcher = SongMatcher(SavedMatches(database), YouTubeSearch { listOf(song) })
        matcher.remember(listOf(SpotifySong("spotify:track:1", "Alpha", listOf("Artist"), durationMs = 200_000)))
        val key = SavedMatches(database).withCertainty(Certainty.Pending).single().key
        matcher.findDue(listOf(key), 1)
        assertEquals("v", matcher.get(listOf(key))[key]?.song?.videoId)
        matcher.choose(key, null)
        assertEquals(0, matcher.findDue(listOf(key), 1))
        assertEquals(Certainty.None, matcher.get(listOf(key))[key]?.certainty)
    }

    @Test
    fun `a change that fails leaves nothing`() = withDatabase { database, _ ->
        val notes = Notes(database)
        notes.put("a", String.serializer(), "1")
        assertFailsWith<IllegalStateException> {
            database.change {
                prepare("DELETE FROM note").use { it.step() }
                error("stopped")
            }
        }
        assertEquals("1", notes.get("a", String.serializer()))
        notes.put("a_b", String.serializer(), "2")
        notes.removeAll("a_")
        assertEquals("1", notes.get("a", String.serializer()))
        assertNull(notes.get("a_b", String.serializer()))
    }
}
