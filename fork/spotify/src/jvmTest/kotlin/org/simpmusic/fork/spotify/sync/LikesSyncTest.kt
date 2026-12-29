/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify.sync

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.simpmusic.fork.spotify.DAY_MS
import org.simpmusic.fork.spotify.MINUTE_MS
import org.simpmusic.fork.spotify.MockSpotify.Reply
import org.simpmusic.fork.spotify.match.SongKey
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LikesSyncTest : SyncTestBase() {
    private val spotifyLikes get() = spotify.liked.keys.toList()

    private fun likeEverywhere(vararg names: String) = names.forEach {
        spotify.like(it)
        youtube.liked.add(0, "v-$it")
    }

    // Copying

    @Test
    fun `each side gets what only the other has, once`() {
        spotify.like("alpha")
        youtube.liked += "v-beta"
        turnOn(likes = true)
        assertEquals(ListReport("liked", addedToSpotify = 1, addedToYouTube = 1), run().lists.single())
        assertEquals(setOf("v-alpha", "v-beta"), youtube.liked.toSet())
        assertEquals(setOf("alpha", "beta"), spotifyLikes.toSet())
        assertQuiet()
    }

    @Test
    fun `the order of the likes is kept`() {
        listOf("gamma", "beta", "alpha").forEach { spotify.like(it); clock.nowMs += 1000 }
        turnOn(likes = true)
        run()
        assertEquals(listOf("v-alpha", "v-beta", "v-gamma"), youtube.liked)
    }

    @Test
    fun `the order of the likes is kept over several runs, both ways`() {
        fun songs(name: String) = (10..79).map { "$name$it" }.onEach {
            spotify.track(it, it)
            youtube.song("v-$it", it)
        }
        songs("one").forEach { spotify.like(it); clock.nowMs += 1000 }
        turnOn(likes = true)
        assertTrue(run().lists.single().unfinished)
        run()
        assertEquals(70, youtube.liked.size)
        assertEquals(spotifyLikes.map { "v-$it" }, youtube.liked)

        songs("two").forEach { youtube.liked.add(0, "v-$it") }
        assertTrue(run().lists.single().unfinished)
        run()
        assertEquals(140, spotifyLikes.size)
        assertEquals(youtube.liked, spotifyLikes.map { "v-$it" })
        assertQuiet()
    }

    @Test
    fun `an unsure match is not liked until the user confirms it`(): Unit = runBlocking {
        spotify.track("long", "Omega", seconds = 300)
        youtube.song("v-short", "Omega", seconds = 200)
        spotify.like("long")
        turnOn(likes = true, removals = true)
        assertEquals(1, run().lists.single().notOnYouTube)
        assertTrue(youtube.liked.isEmpty())
        matcher.choose(SongKey.of("Omega", "Artist"), youtube.catalogue.getValue("v-short"))
        run()
        assertEquals(listOf("v-short"), youtube.liked)
        assertQuiet()
    }

    @Test
    fun `two releases of one song are one like`() {
        spotify.track("single", "Alpha")
        spotify.like("alpha")
        spotify.like("single")
        turnOn(likes = true, removals = true)
        run()
        assertEquals(1, youtube.liked.size)
        assertQuiet()
        // Unliking one of them leaves the other, so the song stays.
        spotify.liked -= spotifyLikes.first()
        assertQuiet()
        assertEquals(1, youtube.liked.size)
    }

    @Test
    fun `a video id YouTube changed is still the same song`() {
        spotify.like("alpha")
        spotify.like("beta")
        turnOn(likes = true, removals = true)
        run()
        youtube.song("v-alpha-2", "Alpha")
        youtube.liked[youtube.liked.indexOf("v-alpha")] = "v-alpha-2"
        assertQuiet()
        assertEquals(2, spotifyLikes.size)
    }

    @Test
    fun `a preview changes nothing`(): Unit = runBlocking {
        likeEverywhere("alpha")
        spotify.like("beta")
        youtube.liked += "v-gamma"
        assertEquals(SyncPreview(onBoth = 1, onlySpotify = 1, onlyYouTube = 1), sync.previewLikes())
        assertTrue(youtube.changes.isEmpty() && spotify.changes.isEmpty() && store.lists.isEmpty())
    }

    @Test
    fun `a preview reads both sides at once`(): Unit = runBlocking {
        likeEverywhere("alpha")
        val spotifyAsked = CompletableDeferred<Unit>()
        val youtubeAsked = CountDownLatch(1)
        spotify.trouble = {
            spotifyAsked.complete(Unit)
            check(youtubeAsked.await(20, TimeUnit.SECONDS)) { "YouTube Music has to wait for Spotify" }
            null
        }
        youtube.beforeLikes = {
            youtubeAsked.countDown()
            spotifyAsked.await()
        }
        assertEquals(SyncPreview(onBoth = 1, onlySpotify = 0, onlyYouTube = 0), withTimeout(30_000) { sync.previewLikes() })
    }

    @Test
    fun `a preview fails when one side does`(): Unit = runBlocking {
        youtube.beforeLikes = { throw IOException("offline") }
        assertFailsWith<IOException> { sync.previewLikes() }
    }

    // Removals

    @Test
    fun `a removed like is not put back, and by default stays on the other side`() {
        likeEverywhere("alpha", "beta", "gamma")
        turnOn(likes = true)
        run()
        youtube.liked -= "v-alpha"
        spotify.liked -= "beta"
        assertQuiet(3)
        assertTrue("alpha" in spotifyLikes && "v-beta" in youtube.liked)
    }

    @Test
    fun `with removals on it goes on both sides, and doesn't come back`() {
        likeEverywhere("alpha", "beta", "gamma")
        turnOn(likes = true, removals = true)
        run()
        youtube.liked -= "v-alpha"
        spotify.liked -= "beta"
        assertQuiet(1) // one look may be wrong
        val report = run().lists.single()
        assertEquals(1 to 1, report.removedFromSpotify to report.removedFromYouTube)
        assertEquals(listOf("gamma"), spotifyLikes)
        assertEquals(listOf("v-gamma"), youtube.liked)
        assertQuiet()
    }

    @Test
    fun `a song liked again is copied again`() {
        likeEverywhere("alpha", "beta")
        turnOn(likes = true)
        run()
        youtube.liked -= "v-alpha"
        run()
        spotify.like("alpha")
        run()
        assertTrue("v-alpha" in youtube.liked)
        assertQuiet()
    }

    // Safety: listings

    @Test
    fun `a partial listing changes nothing at all`() {
        likeEverywhere("alpha", "beta", "gamma")
        turnOn(likes = true, removals = true)
        run()
        val memory = store.lists.toMap()

        spotify.liked -= "alpha"
        spotify.missingRows = 1
        assertEquals(Untouched.PartialListing, run().lists.single().untouched)
        spotify.missingRows = 0
        spotify.like("alpha")

        youtube.likedShown = listOf("v-alpha")
        youtube.complete = false
        assertEquals(Untouched.PartialListing, run().lists.single().untouched)
        assertTrue(youtube.changes.isEmpty() && spotify.changes.isEmpty())
        assertEquals(memory, store.lists.toMap())
    }

    @Test
    fun `a page that fails halfway changes nothing`() {
        likeEverywhere("alpha", "beta", "gamma")
        turnOn(likes = true, removals = true)
        run()
        spotify.pageSize = 1
        spotify.trouble = { if (it.query["offset"] == "2") Reply(500) else null }
        assertIs<SyncProblem.Failed>(run().problem)
        assertTrue(youtube.changes.isEmpty() && spotify.changes.isEmpty())
    }

    @Test
    fun `an empty listing where songs were changes nothing`() {
        likeEverywhere("alpha", "beta")
        turnOn(likes = true, removals = true)
        run()
        youtube.likedShown = emptyList()
        assertEquals(Untouched.SuspiciouslyEmpty, run().lists.single().untouched)
        youtube.likedShown = null
        val likes = spotify.liked.toMap()
        spotify.liked.clear()
        assertEquals(Untouched.SuspiciouslyEmpty, run().lists.single().untouched)
        assertTrue(youtube.changes.isEmpty() && spotify.changes.isEmpty())
        spotify.liked += likes
        assertQuiet()
    }

    @Test
    fun `many removals at once wait for the user`() {
        val names = (1..12).map { "song$it" }
        names.forEach { spotify.track(it, "Song$it"); youtube.song("v-$it", "Song$it"); likeEverywhere(it) }
        turnOn(likes = true, removals = true)
        run()
        repeat(6) { youtube.liked.removeAt(0) }
        assertQuiet(1)
        assertEquals(6, run().lists.single().heldRemovals)
        assertEquals(12, spotifyLikes.size)
        assertEquals(6, run("liked").lists.single().removedFromSpotify)
        assertEquals(6, spotifyLikes.size)
        assertQuiet()
    }

    // Safety: the sync's own recent changes

    @Test
    fun `a copy just made and not listed yet isn't gone, and isn't made twice`() {
        likeEverywhere("alpha")
        spotify.like("beta")
        turnOn(likes = true, removals = true)
        youtube.likedShown = listOf("v-alpha") // YouTube lists late
        runNow()
        assertEquals(listOf("like [v-beta]"), youtube.changes)
        clock.nowMs += 10 * MINUTE_MS
        runNow()
        assertEquals(listOf("like [v-beta]"), youtube.changes)
        assertTrue("beta" in spotifyLikes)
        youtube.likedShown = null
        assertQuiet()
        assertTrue("beta" in spotifyLikes)
    }

    @Test
    fun `a copy that was listed and vanishes within minutes isn't gone`() {
        likeEverywhere("alpha")
        spotify.like("beta")
        turnOn(likes = true, removals = true)
        runNow()
        clock.nowMs += MINUTE_MS
        runNow()
        youtube.likedShown = listOf("v-alpha")
        clock.nowMs += MINUTE_MS
        runNow()
        assertTrue("beta" in spotifyLikes)
    }

    @Test
    fun `a copy YouTube never kept is not made forever, and its original stays`() {
        likeEverywhere("alpha")
        spotify.like("beta")
        turnOn(likes = true, removals = true)
        youtube.likedShown = listOf("v-alpha")
        run()
        assertQuiet(3)
        assertTrue("beta" in spotifyLikes)
    }

    @Test
    fun `a removal the list doesn't show yet isn't taken for a new like`() {
        likeEverywhere("alpha", "beta")
        turnOn(likes = true, removals = true)
        run()
        spotify.liked -= "beta"
        assertQuiet(1)
        clock.nowMs += 60 * MINUTE_MS
        val shown = youtube.liked.toList()
        runNow()
        assertEquals(listOf("v-alpha"), youtube.liked)
        youtube.likedShown = shown
        clock.nowMs += 5 * MINUTE_MS
        runNow()
        assertEquals(listOf("alpha"), spotifyLikes)
        youtube.likedShown = null
        assertQuiet()
        assertEquals(listOf("alpha"), spotifyLikes)
    }

    @Test
    fun `a like taken back before its copy shows up is taken back there too`() {
        likeEverywhere("alpha")
        spotify.like("beta")
        turnOn(likes = true, removals = true)
        youtube.likedShown = listOf("v-alpha")
        runNow()
        spotify.liked -= "beta"
        clock.nowMs += 5 * MINUTE_MS
        runNow()
        youtube.likedShown = null
        run()
        run()
        assertEquals(listOf("alpha"), spotifyLikes)
        assertEquals(listOf("v-alpha"), youtube.liked)
    }

    // Safety: interruptions

    @Test
    fun `stopped before a copy is made, the next runs make it`() {
        spotify.like("alpha")
        turnOn(likes = true)
        youtube.failBefore = CancellationException("stopped")
        assertFailsWith<CancellationException> { run() }
        clock.nowMs += MINUTE_MS
        runNow()
        assertTrue(youtube.liked.isEmpty()) // it may only not be listed yet
        run()
        assertEquals(listOf("v-alpha"), youtube.liked)
        assertQuiet()
    }

    @Test
    fun `stopped after a copy is made, it isn't made again or copied back`() {
        spotify.like("alpha")
        turnOn(likes = true)
        youtube.failAfter = IOException("the answer got lost")
        assertIs<SyncProblem.Failed>(run().problem)
        assertQuiet()
        assertEquals(listOf("v-alpha"), youtube.liked)
        assertEquals(listOf("alpha"), spotifyLikes)
    }

    @Test
    fun `stopped after a removal, it isn't undone`() {
        likeEverywhere("alpha", "beta")
        turnOn(likes = true, removals = true)
        run()
        spotify.liked -= "beta"
        assertQuiet(1)
        youtube.failAfter = IOException("the answer got lost")
        assertIs<SyncProblem.Failed>(run().problem)
        assertQuiet()
        assertEquals(listOf("alpha"), spotifyLikes)
        assertEquals(listOf("v-alpha"), youtube.liked)
    }

    @Test
    fun `a rate limit halfway keeps what was done`() {
        listOf("alpha", "beta").forEach(spotify::like)
        youtube.liked += "v-gamma"
        turnOn(likes = true)
        spotify.trouble = { if (it.method == "PUT") Reply(429, "{}", mapOf("Retry-After" to "7200")) else null }
        val until = assertIs<SyncProblem.Paused>(run().problem).untilMs
        spotify.trouble = { null }
        val asked = spotify.server.requests.size
        assertIs<SyncProblem.Paused>(run().problem) // still within the break: Spotify isn't asked
        assertEquals(asked, spotify.server.requests.size)

        clock.nowMs = until
        run()
        assertEquals(setOf("alpha", "beta", "gamma"), spotifyLikes.toSet())
        assertEquals(setOf("v-alpha", "v-beta", "v-gamma"), youtube.liked.toSet())
        assertEquals(3, youtube.liked.size)
        assertQuiet()
    }

    @Test
    fun `a search Spotify didn't answer isn't a missing song`() {
        youtube.liked += "v-alpha"
        turnOn(likes = true)
        spotify.trouble = { if (it.path == "/v1/search") Reply(503) else null }
        assertTrue(run().lists.single().unfinished)
        spotify.trouble = { null }
        run()
        assertEquals(listOf("alpha"), spotifyLikes)
    }

    @Test
    fun `a song Spotify can't be asked about doesn't hold up the others`() {
        youtube.liked += listOf("v-alpha", "v-beta", "v-gamma")
        turnOn(likes = true)
        spotify.trouble = { if (it.path == "/v1/search" && it.query["q"].orEmpty().startsWith("beta")) Reply(400) else null }
        val run = run()
        assertNull(run.problem)
        assertEquals(1, run.lists.single().notOnSpotify)
        assertEquals(setOf("alpha", "gamma"), spotifyLikes.toSet())
        assertQuiet()
        spotify.trouble = { null }
        clock.nowMs += 7 * DAY_MS
        run()
        assertTrue("beta" in spotifyLikes)
    }

    @Test
    fun `a search Spotify answers wrongly for every song says nothing about the songs`() {
        val names = (10..16).map { "song$it" }
        names.forEach { spotify.track(it, it); youtube.song("v-$it", it); youtube.liked += "v-$it" }
        turnOn(likes = true)
        spotify.trouble = { if (it.path == "/v1/search") Reply(400) else null }
        assertTrue(run().lists.single().unfinished)
        spotify.trouble = { null }
        run()
        assertEquals(names.toSet(), spotifyLikes.toSet())
    }
}
