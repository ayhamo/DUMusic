/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import io.ktor.http.Url
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.simpmusic.fork.spotify.HOUR_MS
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.developer.BrowserAnswer
import org.simpmusic.fork.spotify.developer.DeveloperAccount
import org.simpmusic.fork.spotify.http.SpotifyHttp
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.sync.TwoWaySync
import org.simpmusic.fork.spotify.sync.YouTubeAccount
import org.simpmusic.fork.spotifyapp.SyncState.ConnectTrouble
import org.simpmusic.fork.spotifyapp.signin.SavedConnection
import org.simpmusic.fork.spotifyapp.store.Notes
import org.simpmusic.fork.spotifyapp.store.SavedMatches
import org.simpmusic.fork.spotifyapp.store.SavedSync
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase
import org.simpmusic.fork.spotifyapp.sync.SyncKeeper
import org.simpmusic.fork.spotifyapp.youtube.LibraryAccount
import java.net.HttpURLConnection
import java.net.ServerSocket
import java.net.URI
import java.util.concurrent.CountDownLatch
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The sync as the app runs it, between a mock Spotify and YouTube Music's own page format. */
class SyncKeeperTest {
    private class App(own: SpotifyDatabase, changeAccount: (YouTubeAccount) -> YouTubeAccount = { it }) {
        val spotify = TestSpotify()
        val youtube = TestYouTube()
        val settings = TestSettings()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val planned = HashMap<SpotifyJob, Long>()
        var channel: String? = "me"

        @Volatile
        var nowMs = 1_800_000_000_000L
        private val time = Time({ nowMs }, { nowMs += it })
        private val http = SpotifyHttp(time = time)
        private val port = ServerSocket(0).use { it.localPort }
        private val store = SavedSync(Notes(own))
        private val scheduler = object : JobScheduler {
            override fun runAt(job: SpotifyJob, timeMs: Long) = Unit.also { planned[job] = timeMs }

            override fun cancel(job: SpotifyJob) = Unit.also { planned -= job }
        }
        private val account = DeveloperAccount(http, SavedConnection(settings.manager), time, spotify.url + "/token", spotify.url + "/v1")
        private val library = changeAccount(LibraryAccount(youtube, { channel }, pause = {}))
        private val sync = TwoWaySync(account, library, SongMatcher(SavedMatches(own), YouTubeSearch { emptyList() }, time), store, scheduler, time)

        fun keeper() = SyncKeeper(account, library, sync, store, scope, BrowserAnswer(port), { nowMs })
        val keeper = keeper()

        /** The user agrees, or not, in the browser. */
        suspend fun connect(answer: String = "code=abc") = withTimeout(20_000) {
            val seen = CountDownLatch(1) // an answer at once would end "connecting" before it is looked at
            keeper.connect("a".repeat(32), "done") { address ->
                val state = Url(address).parameters["state"]
                thread {
                    seen.await()
                    val call = URI("http://127.0.0.1:$port/callback?$answer&state=$state").toURL().openConnection() as HttpURLConnection
                    call.inputStream.close()
                }
            }
            keeper.state.first { it.connecting }
            seen.countDown()
            keeper.state.first { !it.connecting && (it.account != null || it.connectTrouble != null) }
        }

        /** Previews and turns on, then runs the first sync. */
        suspend fun turnOn(choice: SyncChoice): SyncForecast {
            val forecast = keeper.preview(choice)
            assertTrue(keeper.turnOn(choice))
            run()
            return forecast
        }

        suspend fun run(vararg allowed: ListOutcome): SyncReport {
            nowMs += HOUR_MS
            keeper.run(allowed.associate { it.id to it.held })
            return assertNotNull(keeper.state.value.report)
        }

        /** The same song on both services. */
        fun both(name: String) {
            spotify.song("s-$name", "Song $name")
            youtube.song("v-$name", "Song $name")
        }

        fun close() {
            scope.cancel()
            http.close()
            spotify.close()
        }
    }

    private fun test(changeAccount: (YouTubeAccount) -> YouTubeAccount = { it }, run: suspend (App) -> Unit) = withDatabase { own, _ ->
        val app = App(own, changeAccount)
        try {
            run(app)
        } finally {
            app.close()
        }
    }

    private val likes = SyncChoice(likes = true, removals = true)

    @Test
    fun `it is off, and connecting alone changes nothing`() = test { app ->
        app.keeper.refresh()
        assertEquals(SyncState(), app.keeper.state.value)
        assertEquals("Me", app.connect().account)
        app.nowMs += HOUR_MS
        app.keeper.run()
        assertNull(app.keeper.state.value.report)
        assertTrue(app.planned.isEmpty())
        assertTrue(app.spotify.changes.isEmpty() && app.youtube.changes.isEmpty())
    }

    @Test
    fun `the tokens are only in the app's settings`() = withDatabase { own, folder ->
        val app = App(own)
        try {
            app.connect()
            assertTrue("secret-refresh" in app.settings["fork_spotify_connection"] as String)
            assertFalse("secret" in app.keeper.state.value.toString())
            app.both("a")
            app.spotify.liked += "s-a"
            app.turnOn(likes)
            folder.listFiles().orEmpty().forEach { assertFalse("secret" in it.readText(Charsets.ISO_8859_1), it.name) }
            app.keeper.disconnect()
            withTimeout(10_000) { app.keeper.state.first { it.account == null && !it.choice.any } }
            assertEquals("", app.settings["fork_spotify_connection"])
            assertTrue(app.planned.isEmpty())
        } finally {
            app.close()
        }
    }

    @Test
    fun `saying no in the browser connects nothing`() = test { app ->
        assertEquals(ConnectTrouble.Refused, app.connect("error=access_denied").connectTrouble)
        assertNull(app.keeper.state.value.account)
    }

    @Test
    fun `it can't be turned on without having seen the preview of that choice`() = test { app ->
        app.connect()
        app.both("a")
        app.spotify.liked += "s-a"
        assertFalse(app.keeper.turnOn(likes))
        val forecast = app.keeper.preview(likes)
        assertEquals(SyncForecast.Likes.Count(onBoth = 0, onlySpotify = 1, onlyYouTube = 0), forecast.likes)
        assertFalse(app.keeper.turnOn(likes.copy(allPlaylists = true)))
        assertTrue(app.planned.isEmpty())
        assertTrue(app.spotify.changes.isEmpty() && app.youtube.changes.isEmpty(), "a preview changes nothing")
        assertTrue(app.keeper.turnOn(likes))
        assertEquals(setOf(SpotifyJob.Sync), app.planned.keys)
    }

    @Test
    fun `playlists are joined by name and made where they are missing`() = test { app ->
        app.connect()
        listOf("a", "b").forEach(app::both)
        app.spotify.playlists["1"] = TestSpotify.Playlist("Both", ids = mutableListOf("s-a"))
        app.spotify.playlists["2"] = TestSpotify.Playlist("Spotify's", ids = mutableListOf("s-b"))
        app.spotify.playlists["3"] = TestSpotify.Playlist("Someone's", owner = "other")
        app.youtube.playlists["PLx"] = TestYouTube.Playlist("Both", mutableListOf("v-a"))
        app.youtube.playlists["PLy"] = TestYouTube.Playlist("YouTube's")

        val forecast = app.turnOn(SyncChoice(allPlaylists = true))
        assertEquals(SyncForecast(null, listOf("Both"), listOf("Spotify's"), listOf("YouTube's")), forecast)
        assertEquals(setOf("Both", "YouTube's", "Spotify's"), app.youtube.playlists.values.map { it.name }.toSet())
        assertEquals(setOf("Both", "YouTube's", "Spotify's", "Someone's"), app.spotify.playlists.values.map { it.name }.toSet())
        val again = app.keeper.preview(SyncChoice(allPlaylists = true))
        assertEquals(SyncForecast(joined = listOf("Both", "Spotify's", "YouTube's")), again.copy(joined = again.joined.sorted()))
    }

    @Test
    fun `all playlists leaves out those others share, in the preview and in the sync`() = test { app ->
        app.connect()
        app.spotify.playlists["1"] = TestSpotify.Playlist("Mix", owner = "other", collaborative = true)
        app.youtube.playlists["PLx"] = TestYouTube.Playlist("Mix")
        assertEquals(listOf("Mix"), app.keeper.preview(SyncChoice(spotifyIds = setOf("1"))).joined)
        assertEquals(SyncForecast(newOnSpotify = listOf("Mix")), app.turnOn(SyncChoice(allPlaylists = true)))
        assertEquals(listOf("other", "me"), app.spotify.playlists.values.map { it.owner })
        assertEquals(SyncForecast(joined = listOf("Mix")), app.keeper.preview(SyncChoice(allPlaylists = true)))
        assertEquals(1, app.youtube.playlists.size)
    }

    @Test
    fun `many removals wait for the user, and the report outlives the app`() = test { app ->
        app.connect()
        val names = List(20) { "$it" }
        names.forEach { name ->
            app.both(name)
            app.spotify.liked += "s-$name"
            app.youtube.liked += "v-$name"
        }
        app.turnOn(likes)
        repeat(10) { app.youtube.liked.removeAt(0) }
        assertEquals(0, app.run().lists.single().heldRemovals, "one look isn't enough")
        val held = app.run().lists.single()
        assertEquals(10 to 0, held.heldRemovals to held.removedFromSpotify)
        assertEquals(20, app.spotify.liked.size)

        val restarted = app.keeper()
        restarted.refresh()
        assertEquals(held, restarted.state.value.report?.lists?.single())
        assertEquals(likes, restarted.state.value.choice)

        assertEquals(10, app.run(held).lists.single().removedFromSpotify)
        assertEquals(10, app.spotify.liked.size)
    }

    @Test
    fun `without the switch for removals nothing is ever taken away`() = test { app ->
        app.connect()
        listOf("a", "b", "c").forEach { name ->
            app.both(name)
            app.spotify.liked += "s-$name"
            app.youtube.liked += "v-$name"
        }
        app.turnOn(SyncChoice(likes = true))
        app.youtube.liked -= "v-a"
        app.run()
        app.run()
        assertEquals(3, app.spotify.liked.size)
        assertFalse("v-a" in app.youtube.liked, "and it isn't put back either")
    }

    @Test
    fun `another YouTube account stops it`() = test { app ->
        app.connect()
        app.both("a")
        app.spotify.liked += "s-a"
        app.turnOn(likes)
        app.channel = "someone else"
        assertEquals(SyncReport.Problem.OtherYouTubeAccount, app.run().problem)
        app.channel = null
        assertEquals(SyncReport.Problem.NotSignedInToYouTube, app.run().problem)
    }

    /** 4,400 likes are in step. Then so many new ones come that YouTube Music, which shows 5,000, drops the oldest from its list. */
    private suspend fun likeBeyondTheLimit(app: App, new: Int = 650): ListOutcome {
        app.connect()
        repeat(4_400) {
            app.both("$it")
            app.spotify.liked += "s-$it"
            app.youtube.liked += "v-$it"
        }
        app.turnOn(likes)
        assertTrue(app.spotify.changes.isEmpty())
        repeat(new) { app.youtube.liked.add(0, app.youtube.song("new-$it", "New $it")) }
        return app.run().lists.single()
    }

    @Test
    fun `a new like that pushes an old one out of YouTube's list deletes nothing on Spotify`() = test { app ->
        assertEquals(ListOutcome.Reason.PartialListing, likeBeyondTheLimit(app).untouched)
        assertTrue(app.spotify.changes.isEmpty())
        assertEquals(4_400, app.spotify.liked.size)
        assertEquals(SyncForecast.Likes.Unreadable, app.keeper.preview(likes).likes)
    }

    /** Shows that the test above can fail: with a list that wrongly calls itself complete and counted, likes are lost. */
    @Test
    fun `the same with a dishonest list would delete`() = test(::Dishonest) { app ->
        assertEquals(0, likeBeyondTheLimit(app, new = 620).removedFromSpotify)
        assertEquals(20, app.run().lists.single().removedFromSpotify)
        assertEquals(4_380, app.spotify.liked.size)
    }

    private class Dishonest(private val account: YouTubeAccount) : YouTubeAccount by account {
        override suspend fun likedSongs() = Listing(account.likedSongs().items, complete = true)
    }
}
