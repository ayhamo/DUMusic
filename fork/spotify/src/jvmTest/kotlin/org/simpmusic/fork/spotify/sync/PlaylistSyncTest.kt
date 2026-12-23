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
package org.simpmusic.fork.spotify.sync

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotify.MINUTE_MS
import org.simpmusic.fork.spotify.MockSpotify.Reply
import org.simpmusic.fork.spotify.developer.TestSpotifyAccount
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class PlaylistSyncTest : SyncTestBase() {
    private fun onSpotify(id: String, name: String, vararg tracks: String, owner: String = "me") {
        spotify.playlists[id] = TestSpotifyAccount.Playlist(name, owner, tracks.toMutableList())
    }

    private fun onYouTube(id: String, name: String, vararg songs: String) {
        youtube.playlists[id] = TestYouTubeAccount.Playlist(name, songs.map { "v-$it" }.toMutableList())
    }

    private fun youtubeSongs(name: String) = youtube.playlists.values.single { it.name == name }.songs.toList()

    private fun spotifySongs(name: String) = spotify.playlists.values.single { it.name == name }.tracks.toList()

    @Test
    fun `playlists are copied both ways in their order, followed ones aren't`() {
        onSpotify("road", "Road", "gamma", "alpha", "beta")
        onSpotify("lofi", "Lofi", "delta", owner = "someone")
        onYouTube("gym", "Gym", "delta", "alpha")
        turnOn(playlists = true)
        run()
        assertEquals(listOf("v-gamma", "v-alpha", "v-beta"), youtubeSongs("Road"))
        assertEquals(listOf("delta", "alpha"), spotifySongs("Gym"))
        assertEquals(setOf("Gym", "Road"), youtube.playlists.values.map { it.name }.toSet())
        assertQuiet()
    }

    @Test
    fun `only chosen playlists are copied`(): Unit = runBlocking {
        onSpotify("road", "Road", "alpha")
        onSpotify("home", "Home", "beta")
        onYouTube("gym", "Gym", "delta")
        sync.choose(likes = false, PlaylistChoice(spotifyIds = setOf("home")), carryRemovals = false)
        run()
        assertEquals(setOf("Gym", "Home"), youtube.playlists.values.map { it.name }.toSet())
        assertEquals(2, spotify.playlists.size)
        assertQuiet()
    }

    @Test
    fun `playlists of the same name become a pair instead of copies`() {
        onSpotify("road", "Road", "alpha")
        onYouTube("other", "Road", "beta")
        turnOn(playlists = true, removals = true)
        run()
        assertEquals(1 to 1, spotify.playlists.size to youtube.playlists.size)
        assertEquals(setOf("alpha", "beta"), spotifySongs("Road").toSet())
        assertEquals(setOf("v-alpha", "v-beta"), youtubeSongs("Road").toSet())
        assertQuiet()
    }

    @Test
    fun `songs added and removed on either side are carried over`() {
        onSpotify("road", "Road", "alpha", "beta", "gamma")
        turnOn(playlists = true, removals = true)
        run()
        run()
        spotify.playlists.getValue("road").tracks -= "alpha"
        youtube.playlists.getValue("yt1").songs.apply { remove("v-beta"); add("v-delta") }
        run()
        assertEquals(listOf("beta", "gamma", "delta"), spotifySongs("Road")) // new songs at once, removals on a second look
        run()
        assertEquals(listOf("gamma", "delta"), spotifySongs("Road"))
        assertEquals(listOf("v-gamma", "v-delta"), youtubeSongs("Road"))
        assertQuiet()
    }

    @Test
    fun `a new name is carried over once`() {
        onSpotify("road", "Road", "alpha")
        turnOn(playlists = true)
        run()
        youtube.playlists.getValue("yt1").name = "Trip"
        run()
        assertEquals("Trip", spotify.playlists.getValue("road").name)
        spotify.playlists.getValue("road").name = "Journey"
        run()
        assertEquals("Journey", youtube.playlists.getValue("yt1").name)
        assertQuiet()
    }

    @Test
    fun `a playlist deleted on one side stays on the other and isn't made again`() {
        onSpotify("road", "Road", "alpha")
        onSpotify("home", "Home", "beta")
        turnOn(playlists = true, removals = true)
        run()
        youtube.playlists -= "yt1"
        assertEquals(Untouched.DeletedByUser, run().lists.first { it.name == "Road" }.untouched)
        assertQuiet()
        assertEquals(listOf("alpha"), spotifySongs("Road"))
        assertEquals(1, youtube.playlists.size)
    }

    @Test
    fun `a copy just made and not listed yet isn't deleted`() {
        onSpotify("road", "Road", "alpha")
        onYouTube("gym", "Gym", "delta")
        turnOn(playlists = true)
        youtube.playlistsShown = setOf("gym")
        runNow()
        clock.nowMs += 5 * MINUTE_MS
        runNow()
        assertEquals(1, youtube.playlists.values.count { it.name == "Road" })
        assertTrue(store.pairs.none { it.ended })
        // Still unlisted later, but there when asked for: not deleted either.
        run()
        assertTrue(store.pairs.none { it.ended })
        youtube.playlistsShown = null
        assertQuiet()
        assertEquals(listOf("v-alpha"), youtubeSongs("Road"))
    }

    @Test
    fun `no playlists listed at all, or not all of them, changes nothing`() {
        onSpotify("road", "Road", "alpha")
        turnOn(playlists = true, removals = true)
        run()
        val before = youtube.changes.size to spotify.changes.size
        youtube.playlistsShown = emptySet()
        assertEquals(Untouched.SuspiciouslyEmpty, run().lists.single().untouched)
        youtube.playlistsShown = null
        youtube.complete = false
        assertEquals(Untouched.PartialListing, run().lists.single().untouched)
        youtube.complete = true
        spotify.missingRows = 1
        assertEquals(Untouched.PartialListing, run().lists.single().untouched)
        assertEquals(before, youtube.changes.size to spotify.changes.size)
        assertTrue(store.pairs.none { it.ended })
    }

    @Test
    fun `a playlist whose songs vanish keeps them on the other side`() {
        onSpotify("road", "Road", "alpha", "beta")
        turnOn(playlists = true, removals = true)
        run()
        run()
        youtube.playlists.getValue("yt1").songs.clear()
        assertEquals(Untouched.SuspiciouslyEmpty, run().lists.single().untouched)
        assertEquals(listOf("alpha", "beta"), spotifySongs("Road"))
    }

    @Test
    fun `stopped after making a copy but before noting it, the copy is found again`() {
        onSpotify("road", "Road", "alpha")
        onYouTube("gym", "Gym", "delta")
        turnOn(playlists = true)
        youtube.failAfter = CancellationException("stopped")
        assertFailsWith<CancellationException> { run() }
        assertEquals(2, youtube.playlists.size)
        runNow()
        assertEquals(2, youtube.playlists.size)
        run()
        assertEquals(listOf("v-alpha"), youtubeSongs("Road"))
        assertQuiet()
    }

    @Test
    fun `stopped before making a copy, it is made later`() {
        onSpotify("road", "Road", "alpha")
        turnOn(playlists = true)
        youtube.failBefore = IOException("offline")
        assertEquals(Untouched.Failed, run().lists.single().untouched)
        runNow()
        assertTrue(youtube.playlists.isEmpty())
        run()
        assertEquals(listOf("v-alpha"), youtubeSongs("Road"))
        assertEquals(1, youtube.playlists.size)
    }

    @Test
    fun `a playlist without its name is neither paired nor does it rename the other`() {
        onSpotify("road", "Road", "alpha")
        turnOn(playlists = true)
        run()
        onSpotify("nameless", "", "beta")
        spotify.playlists.getValue("road").name = ""
        assertQuiet()
        assertEquals(listOf("Road"), youtube.playlists.values.map { it.name })
    }

    @Test
    fun `no twin is made where a playlist couldn't be read`() {
        onYouTube("gym", "Gym", "delta")
        turnOn(playlists = true)
        spotify.trouble = {
            if (it.path == "/v1/me/playlists" && it.method == "GET") Reply(200, """{"total":1,"next":null,"items":[null]}""") else null
        }
        assertEquals(Untouched.PartialListing, run().lists.single().untouched)
        assertTrue(spotify.playlists.isEmpty())
        spotify.trouble = { null }
        run()
        assertEquals(listOf("delta"), spotifySongs("Gym"))
    }

    @Test
    fun `nothing is added to a playlist that may have the song already`() {
        onSpotify("road", "Road", "alpha", "beta")
        onYouTube("other", "Road", "alpha")
        turnOn(playlists = true, removals = true)
        youtube.counted = false
        assertEquals(Untouched.PartialListing, run().lists.single().untouched)
        assertEquals(listOf("v-alpha"), youtubeSongs("Road"))
        youtube.counted = true
        run()
        assertEquals(listOf("v-alpha", "v-beta"), youtubeSongs("Road"))
        assertQuiet()
    }

    @Test
    fun `another Spotify account in the middle of a run ends it`() {
        onSpotify("road", "Road", "alpha")
        onSpotify("home", "Home", "beta")
        turnOn(playlists = true)
        youtube.afterChange = { connections.connection = connections.connection!!.copy(userId = "partner") }
        assertEquals(SyncProblem.OtherAccount(Side.Spotify), run().problem)
        assertEquals(1, youtube.changes.size)
        assertEquals(1, youtube.playlists.size)
    }

    @Test
    fun `one failing playlist doesn't stop the others`() {
        onSpotify("road", "Road", "alpha")
        onSpotify("home", "Home", "beta")
        turnOn(playlists = true)
        youtube.failBefore = IOException("offline")
        run()
        assertEquals(listOf("v-beta"), youtubeSongs("Home"))
    }
}
