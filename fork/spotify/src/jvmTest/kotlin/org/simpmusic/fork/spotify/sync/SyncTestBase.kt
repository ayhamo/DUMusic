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
import kotlinx.serialization.json.Json
import org.simpmusic.fork.spotify.HOUR_MS
import org.simpmusic.fork.spotify.TestScheduler
import org.simpmusic.fork.spotify.TestTime
import org.simpmusic.fork.spotify.developer.Connection
import org.simpmusic.fork.spotify.developer.DeveloperAccount
import org.simpmusic.fork.spotify.developer.TestConnectionStore
import org.simpmusic.fork.spotify.developer.TestSpotifyAccount
import org.simpmusic.fork.spotify.http.SpotifyHttp
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.TestMatchStore
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.match.plainText
import kotlin.test.AfterTest
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Keeps everything as JSON, as an app would. */
class TestSyncStore : SyncStore {
    var settings = SyncSettings()
    val lists = HashMap<String, String>()
    var pairs = emptyList<PlaylistPair>()

    override suspend fun settings() = settings

    override suspend fun save(settings: SyncSettings) {
        this.settings = settings
    }

    override suspend fun list(id: String) = lists[id]?.let { Json.decodeFromString(ListRecord.serializer(), it) }

    override suspend fun save(id: String, record: ListRecord) {
        lists[id] = Json.encodeToString(ListRecord.serializer(), record)
    }

    override suspend fun pairs() = pairs

    override suspend fun save(pairs: List<PlaylistPair>) {
        this.pairs = pairs
    }

    override suspend fun forgetLists() {
        lists.clear()
        pairs = emptyList()
    }
}

/** Both accounts and the sync between them. Songs a, b, c… exist on both services. */
abstract class SyncTestBase {
    protected val clock = TestTime()
    protected val spotify = TestSpotifyAccount(clock)
    protected val youtube = TestYouTubeAccount()
    protected val store = TestSyncStore()
    protected val scheduler = TestScheduler()
    protected val connections = TestConnectionStore(Connection("0".repeat(32), "token", "refresh", Long.MAX_VALUE, "me", "Me"))
    private val http = SpotifyHttp(time = clock.time)
    private val search = YouTubeSearch { query ->
        val words = plainText(query).split(' ')
        youtube.catalogue.values.filter { song -> plainText(song.title).split(' ').any { it in words } }
    }
    protected val matches = TestMatchStore()
    protected val matcher = SongMatcher(matches, search, clock.time)
    private val account = DeveloperAccount(http, connections, clock.time, spotify.url + "/token", spotify.url + "/v1")
    protected val sync = TwoWaySync(account, youtube, matcher, store, scheduler, clock.time)

    init {
        for (name in listOf("Alpha", "Beta", "Gamma", "Delta")) {
            spotify.track(name.lowercase(), name)
            youtube.song("v-" + name.lowercase(), name)
        }
    }

    @AfterTest
    fun close() {
        http.close()
        spotify.server.close()
    }

    protected fun turnOn(likes: Boolean = false, playlists: Boolean = false, removals: Boolean = false) =
        runBlocking { sync.choose(likes, PlaylistChoice(all = playlists), removals) }

    /** A run, an hour after whatever was before. */
    protected fun run(vararg allowed: String): SyncRun {
        clock.nowMs += HOUR_MS
        return runNow(*allowed)
    }

    protected fun runNow(vararg allowed: String): SyncRun = runBlocking { sync.run(allowed.toSet()) }

    /** Fails the test when a run changes anything. */
    protected fun assertQuiet(runs: Int = 2) = repeat(runs) {
        val before = youtube.changes.size to spotify.changes.size
        val run = run()
        assertNull(run.problem)
        assertEquals(before, youtube.changes.size to spotify.changes.size, "changed something: ${youtube.changes} ${spotify.changes}")
    }
}
