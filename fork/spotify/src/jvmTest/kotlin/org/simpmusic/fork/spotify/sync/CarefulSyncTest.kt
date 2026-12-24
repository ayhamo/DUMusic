/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.sync

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotify.DAY_MS
import org.simpmusic.fork.spotify.MINUTE_MS
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.developer.TestSpotifyAccount
import org.simpmusic.fork.spotify.match.Certainty
import org.simpmusic.fork.spotify.match.SongKey
import org.simpmusic.fork.spotify.match.SongMatch
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** In doubt nothing is taken away and nothing added. */
class CarefulSyncTest : SyncTestBase() {
    private val spotifyLikes get() = spotify.liked.keys.toList()

    private fun likeEverywhere(vararg names: String) = names.forEach {
        spotify.like(it)
        youtube.liked.add(0, "v-$it")
    }

    private fun songs(count: Int): List<String> = (1..count).map { "song$it" }.onEach {
        spotify.track(it, "Song$it")
        youtube.song("v-$it", "Song$it")
    }

    // Listings that lack songs

    @Test
    fun `a song Spotify doesn't name, or doesn't show, isn't taken away`() {
        likeEverywhere("alpha", "beta", "gamma")
        turnOn(likes = true, removals = true)
        run()
        val nameless = """{"type":"track","uri":"spotify:track:beta","name":"","artists":[],"duration_ms":0}"""
        listOf(nameless, "null", """{"something":"new"}""").forEach { answer ->
            spotify.row = { id -> answer.takeIf { id == "beta" } }
            assertQuiet(3)
        }
        spotify.row = { null }
        assertQuiet()
        assertEquals(3 to 3, spotify.liked.size to youtube.liked.size)
    }

    @Test
    fun `an episode or an own file in a playlist is no doubt`() {
        spotify.playlists["road"] = TestSpotifyAccount.Playlist("Road", tracks = mutableListOf("alpha", "beta", "file", "talk"))
        spotify.track("file", "File")
        spotify.track("talk", "Talk")
        spotify.row = { id ->
            when (id) {
                "file" -> """{"uri":"spotify:local:a:b:c:1","name":"File","is_local":true}"""
                "talk" -> """{"type":"episode","uri":"spotify:episode:talk","name":"Talk"}"""
                else -> null
            }
        }
        turnOn(playlists = true, removals = true)
        run()
        spotify.playlists.getValue("road").tracks -= "beta"
        run()
        run()
        assertEquals(listOf("v-alpha"), youtube.playlists.values.single().songs)
    }

    @Test
    fun `a list YouTube Music counts differently takes nothing away`() {
        likeEverywhere("alpha", "beta", "gamma")
        turnOn(likes = true, removals = true)
        run()
        youtube.likedShown = listOf("v-alpha")
        youtube.counted = false
        assertQuiet(4)
        youtube.likedShown = null
        youtube.counted = true
        assertQuiet()
        assertEquals(3, spotify.liked.size)
    }

    @Test
    fun `a partly unreadable Spotify answer and a short YouTube list remove nothing`() {
        likeEverywhere("alpha", "beta", "gamma", "delta")
        turnOn(likes = true, removals = true)
        run()
        spotify.row = { id -> "null".takeIf { id == "alpha" || id == "beta" } }
        youtube.likedShown = listOf("v-alpha", "v-delta")
        youtube.counted = false
        assertQuiet(4)
        spotify.row = { null }
        youtube.likedShown = null
        youtube.counted = true
        assertQuiet()
        assertEquals(4 to 4, spotify.liked.size to youtube.liked.size)
    }

    @Test
    fun `a song has to be missing in two runs, one after the other and apart`() {
        likeEverywhere("alpha", "beta")
        turnOn(likes = true, removals = true)
        run()
        repeat(3) { // missing every other time
            youtube.likedShown = listOf("v-alpha")
            assertQuiet(1)
            youtube.likedShown = null
            assertQuiet(1)
        }
        youtube.liked -= "v-beta"
        assertQuiet(1)
        clock.nowMs += MINUTE_MS
        runNow()
        assertEquals(2, spotify.liked.size) // the same answer a minute later says nothing new
        run()
        assertEquals(listOf("alpha"), spotifyLikes)
    }

    // Many removals

    @Test
    fun `at most 25 songs go without asking`() {
        assertEquals(listOf(5, 5, 20, 25, 25), listOf(0, 10, 100, 125, 5_000).map { ListMerge.usualRemovalLimit(it) })
        val names = songs(200)
        names.forEach { likeEverywhere(it) }
        turnOn(likes = true, removals = true)
        run()
        repeat(26) { youtube.liked.removeAt(0) }
        assertQuiet(1)
        assertEquals(26, run().lists.single().heldRemovals)
        assertEquals(200, spotify.liked.size)
        assertEquals(26, run("liked").lists.single().removedFromSpotify)
        assertEquals(174, spotify.liked.size)
    }

    @Test
    fun `only the songs the user confirmed go`() {
        val links = (1..10).map {
            SongLink("s$it", "v$it", setOf("k$it"), Known(Known.State.Here), Known(Known.State.Here, missingSinceMs = 1), spotifyMs = 200_000)
        }
        val spotify = SideList(links.map { SideList.Entry(it.uri, it.keys.single(), null, lengthMs = 200_000) })
        fun plan(confirmed: Set<String>?) =
            ListMerge(spotify, SideList(emptyList()), clock.nowMs, carryRemovals = true, confirmed = confirmed).plan(links)

        val asked = plan(null)
        assertEquals(0 to 10, asked.removals.size to asked.held.size)
        val confirmed = asked.held.filterTo(HashSet()) { "s1|" in it || "s2|" in it }
        val allowed = plan(confirmed)
        assertEquals(listOf("s1", "s2"), allowed.removals.flatMap { it.ids })
        assertEquals(asked.held - confirmed, allowed.held)
        assertTrue(plan(emptySet()).removals.isEmpty())
    }

    @Test
    fun `what a later run holds back isn't covered by the user's word`(): Unit = runBlocking {
        songs(200).forEach { likeEverywhere(it) }
        turnOn(likes = true, removals = true)
        run()
        repeat(26) { youtube.liked.removeAt(0) }
        run()
        val shown = run().lists.single().held
        assertEquals(26, shown.size)
        repeat(40) { youtube.liked.removeAt(0) } // the dialog is still open
        run()
        assertEquals(66, run().lists.single().heldRemovals)
        val done = sync.run(mapOf("liked" to shown)).lists.single()
        assertEquals(26 to 40, done.removedFromSpotify to done.heldRemovals)
        assertEquals(174, spotify.liked.size)
    }

    // Songs of nearly the same name

    @Test
    fun `what an earlier version saved for the parts of a song still holds`() {
        listOf("1", "2").forEach {
            spotify.track("p$it", "Saga (Part $it)")
            youtube.song("v-p$it", "Saga (Part $it)")
            likeEverywhere("p$it")
        }
        store.lists["liked"] = """{"links":[{"uri":"spotify:track:p1","videoId":"v-p1","keys":["saga|artist|"],
            "spotify":{"state":"Here"},"youtube":{"state":"Here"},"spotifyAddedAtMs":1}],"notOnSpotify":{"x":1}}"""
        turnOn(likes = true, removals = true)
        assertQuiet()
        youtube.liked -= "v-p1"
        run()
        run()
        assertEquals(listOf("p2"), spotifyLikes)
        assertEquals(listOf("v-p2"), youtube.liked)
        assertQuiet()
    }

    @Test
    fun `an old link whose video got another id is in doubt and stays`() {
        spotify.track("theme", "Saga (Theme)")
        spotify.like("theme")
        youtube.song("new-id", "Saga", seconds = 230)
        youtube.liked += "new-id"
        store.lists["liked"] = """{"links":[{"uri":"spotify:track:theme","videoId":"old-id","keys":["saga|artist|"],
            "spotify":{"state":"Here"},"youtube":{"state":"Here"}}]}"""
        turnOn(likes = true, removals = true)
        assertQuiet(4)
    }

    @Test
    fun `what was chosen for one part isn't used for the song without a part`(): Unit = runBlocking {
        youtube.song("v-part", "Saga (Part 1)")
        matches.put(
            listOf(
                SongMatch(
                    "saga|artist|", "Saga (Part 1)", listOf("Artist"),
                    certainty = Certainty.Sure, song = youtube.catalogue.getValue("v-part"), chosenByUser = true,
                ),
            ),
        )
        spotify.track("plain", "Saga")
        spotify.like("plain")
        youtube.song("v-plain", "Saga")
        turnOn(likes = true)
        run()
        // It has moved to its own key, and the plain song is looked up by itself.
        val moved = matches.rows.getValue(SongKey.of("Saga (Part 1)", "Artist"))
        assertEquals(true to "v-part", moved.chosenByUser to moved.song?.videoId)
        assertEquals(listOf("v-plain"), youtube.liked)
    }

    @Test
    fun `the same name with another length is neither joined nor copied`() {
        spotify.track("long", "Alpha", seconds = 400)
        spotify.like("long")
        youtube.liked += "v-alpha"
        turnOn(likes = true, removals = true)
        assertEquals(ListReport("liked", notOnYouTube = 1, notOnSpotify = 1), run().lists.single())
        assertQuiet()
    }

    @Test
    fun `a removal leaves a longer song of the same name alone`() {
        spotify.track("long", "Alpha", seconds = 400)
        spotify.like("long")
        likeEverywhere("alpha", "beta")
        turnOn(likes = true, removals = true)
        run()
        youtube.liked -= "v-alpha"
        run()
        run()
        assertEquals(setOf("long", "beta"), spotifyLikes.toSet())
        assertQuiet()
    }

    @Test
    fun `a song of unknown length is not written to an account`() {
        spotify.track("omega", "Omega", seconds = 0)
        youtube.song("v-omega", "Omega")
        spotify.like("omega")
        spotify.track("sigma", "Sigma")
        youtube.song("v-sigma", "Sigma", seconds = 0)
        youtube.liked += "v-sigma"
        turnOn(likes = true)
        assertEquals(ListReport("liked", notOnYouTube = 1, notOnSpotify = 1), run().lists.single())
        assertQuiet()
    }

    // Changes during a run

    @Test
    fun `turning it off in the middle of a run ends the run`() {
        songs(30).forEach(spotify::like)
        turnOn(likes = true)
        youtube.afterChange = { turnOn(likes = false) }
        assertEquals(SyncProblem.Off, run().problem)
        assertEquals(1, youtube.liked.size)
        assertTrue(scheduler.planned.isEmpty())
    }

    @Test
    fun `another YouTube account in the middle of a run ends it`() {
        songs(30).forEach(spotify::like)
        turnOn(likes = true)
        youtube.afterChange = { youtube.signedInAs = "other" }
        assertEquals(SyncProblem.OtherAccount(Side.YouTube), run().problem)
        assertEquals(1, youtube.liked.size)
        assertEquals(clock.nowMs + DAY_MS, scheduler.planned[SpotifyJob.Sync])
    }

    @Test
    fun `switching removals off in the middle of a run stops them, and the new choice runs next`() {
        likeEverywhere("alpha", "beta", "gamma")
        turnOn(likes = true, removals = true)
        run()
        spotify.liked -= setOf("alpha", "beta")
        assertQuiet(1)
        youtube.afterChange = { turnOn(likes = true, removals = false) }
        assertNull(run().problem)
        assertEquals(2, youtube.liked.size)
        assertEquals(clock.nowMs, scheduler.planned[SpotifyJob.Sync])
    }

    // A song that can't be added

    @Test
    fun `a song YouTube refuses stops neither the others nor the playlists, and is given up`(): Unit = runBlocking {
        listOf("alpha", "beta", "gamma").forEach(spotify::like)
        spotify.playlists["road"] = TestSpotifyAccount.Playlist("Road", tracks = mutableListOf("alpha"))
        youtube.refused = setOf("v-beta")
        turnOn(likes = true, playlists = true)
        assertIs<SyncProblem.Failed>(run().problem)
        assertEquals(listOf("v-alpha"), youtube.playlists.values.single().songs)

        val second = run()
        assertNull(second.problem)
        assertTrue(second.lists.first().unfinished)
        assertEquals(setOf("v-alpha", "v-gamma"), youtube.liked.toSet())
        repeat(2) { run() }
        assertTrue(!run().lists.first().unfinished)
        youtube.refused = emptySet()
        assertQuiet()
        assertTrue("beta" in spotifyLikes)
    }

    @Test
    fun `a service that was away for days costs no song its copy`() {
        listOf("alpha", "beta", "gamma").forEach(spotify::like)
        turnOn(likes = true)
        youtube.away = true
        repeat(8) {
            run()
            clock.nowMs += 2 * DAY_MS
        }
        assertTrue(youtube.liked.isEmpty())
        youtube.away = false
        repeat(2) { run() }
        assertEquals(setOf("v-alpha", "v-beta", "v-gamma"), youtube.liked.toSet())
    }
}
