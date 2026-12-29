/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.spotify

import androidx.lifecycle.viewModelScope
import com.maxrave.domain.data.model.browse.album.Track
import com.maxrave.domain.manager.DataStoreManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.simpmusic.fork.spotifyapp.HistoryState
import org.simpmusic.fork.spotifyapp.ListOutcome
import org.simpmusic.fork.spotifyapp.NamedPlaylist
import org.simpmusic.fork.spotifyapp.PlaylistsToSync
import org.simpmusic.fork.spotifyapp.SpotifyHistory
import org.simpmusic.fork.spotifyapp.SpotifyListInfo
import org.simpmusic.fork.spotifyapp.SpotifyLists
import org.simpmusic.fork.spotifyapp.SpotifyOptions
import org.simpmusic.fork.spotifyapp.SpotifyRow
import org.simpmusic.fork.spotifyapp.SpotifySync
import org.simpmusic.fork.spotifyapp.SpotifyTrouble
import org.simpmusic.fork.spotifyapp.SyncChoice
import org.simpmusic.fork.spotifyapp.SyncForecast
import org.simpmusic.fork.spotifyapp.SyncState
import org.simpmusic.fork.spotifyapp.UnmatchedSong
import java.lang.reflect.Proxy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class SpotifyViewModelsTest {
    /** On the thread of the screens, as in the app. */
    private fun onMain(test: suspend CoroutineScope.() -> Unit) =
        runBlocking { withTimeout(30_000) { withContext(Dispatchers.Main, test) } }

    private suspend fun until(done: () -> Boolean) {
        while (!done()) delay(5)
    }

    /** "Made for you" is on, and somebody is signed in. */
    private fun options(): SpotifyOptions {
        val store =
            Proxy.newProxyInstance(javaClass.classLoader, arrayOf(DataStoreManager::class.java)) { _, method, _ ->
                when (method.name) {
                    "getSpdc" -> flowOf("cookie")
                    "getString" -> flowOf("true")
                    else -> error("${method.name} isn't expected")
                }
            }
        return SpotifyOptions(store as DataStoreManager)
    }

    private class Lists : SpotifyLists {
        val mix = SpotifyListInfo("weekly", "Discover Weekly")
        var asked = 0
        var offline = true

        override suspend fun mixes(): List<SpotifyListInfo> {
            asked++
            if (offline) throw SpotifyTrouble(SpotifyTrouble.Kind.Offline)
            return listOf(mix)
        }

        override suspend fun playlists() = emptyList<SpotifyListInfo>()

        override fun open(id: String) = emptyFlow<List<SpotifyRow>>()

        override suspend fun suggestions(key: String) = emptyList<Track>()

        override suspend fun search(query: String) = emptyList<Track>()

        override suspend fun correct(
            key: String,
            track: Track?,
        ) = Unit
    }

    @Test
    fun `mixes that failed are asked for again, at most once a minute`() =
        onMain {
            val lists = Lists()
            val clock = TestTimeSource()
            val model = MadeForYouViewModel(options(), lists, clock)
            val shelf = launch { model.mixes.collect {} }
            until { lists.asked == 1 }
            clock += 59.seconds
            model.retryFailed()
            delay(50)
            assertEquals(1, lists.asked)
            assertTrue(model.mixes.value.isEmpty())

            lists.offline = false
            clock += 1.seconds
            model.retryFailed()
            until { model.mixes.value.isNotEmpty() }
            assertEquals(listOf(lists.mix), model.mixes.value)
            clock += 5.minutes
            model.retryFailed()
            delay(50)
            assertEquals(2, lists.asked)
            shelf.cancel()
            model.viewModelScope.cancel()
        }

    private class History : SpotifyHistory {
        val song = UnmatchedSong("zeta", "Zeta", "Artist", 2, null)
        var refreshed = 0
        override val state = MutableStateFlow(HistoryState())

        override suspend fun refresh() {
            refreshed++
        }

        override fun import(uris: List<String>) = Unit

        override fun undo(importId: Long) = Unit

        override suspend fun unmatched() = listOf(song)
    }

    @Test
    fun `the history is read only while somebody looks`() =
        onMain {
            val history = History()
            val model = SpotifyHistoryViewModel(history)
            delay(50)
            assertEquals(0, history.refreshed)
            val screen = launch { model.page.collect {} }
            until { model.page.value.unmatched == listOf(history.song) && history.refreshed == 1 }
            screen.cancel()
            model.viewModelScope.cancel()
        }

    private class Sync : SpotifySync {
        val lists = PlaylistsToSync(listOf(NamedPlaylist("1", "Mix")), emptyList())
        val answer = CompletableDeferred<Unit>()
        var asked = 0
        override val state = MutableStateFlow(SyncState())
        override val redirectAddress = "http://127.0.0.1"

        override suspend fun playlists(): PlaylistsToSync {
            asked++
            answer.await()
            return lists
        }

        override fun isClientId(text: String) = true

        override suspend fun refresh() = Unit

        override fun connect(
            clientId: String,
            thanks: String,
            openBrowser: (String) -> Unit,
        ) = Unit

        override fun stopConnecting() = Unit

        override fun disconnect() = Unit

        override suspend fun preview(choice: SyncChoice) = SyncForecast()

        override suspend fun turnOn(choice: SyncChoice) = true

        override fun turnOff() = Unit

        override fun syncNow() = Unit

        override fun allowRemovals(list: ListOutcome) = Unit

        override fun startOver() = Unit
    }

    @Test
    fun `playlists are read once at a time and go with their account`() =
        onMain {
            val sync = Sync()
            val model = SpotifySyncViewModel(sync)
            model.loadPlaylists()
            model.loadPlaylists()
            until { sync.asked > 0 }
            assertEquals(1, sync.asked)
            model.disconnect()
            sync.answer.complete(Unit)
            delay(50)
            assertNull(model.playlists.value)

            model.loadPlaylists()
            until { model.playlists.value is Loaded.Here }
            assertEquals(sync.lists, (model.playlists.value as Loaded.Here).value)
            assertEquals(2, sync.asked)
            model.disconnect()
            assertNull(model.playlists.value)
            model.viewModelScope.cancel()
        }
}
