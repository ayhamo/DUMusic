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
package org.simpmusic.fork.spotifyapp.sync

import com.maxrave.logger.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.simpmusic.fork.spotify.developer.BrowserAnswer
import org.simpmusic.fork.spotify.developer.ConnectionRequest
import org.simpmusic.fork.spotify.developer.DeveloperAccount
import org.simpmusic.fork.spotify.developer.DeveloperApi
import org.simpmusic.fork.spotify.model.Listing
import org.simpmusic.fork.spotify.sync.PlaylistChoice
import org.simpmusic.fork.spotify.sync.SyncSettings
import org.simpmusic.fork.spotify.sync.TwoWaySync
import org.simpmusic.fork.spotify.sync.YouTubeAccount
import org.simpmusic.fork.spotifyapp.NamedPlaylist
import org.simpmusic.fork.spotifyapp.PlaylistsToSync
import org.simpmusic.fork.spotifyapp.SpotifySync
import org.simpmusic.fork.spotifyapp.SyncChoice
import org.simpmusic.fork.spotifyapp.SyncForecast
import org.simpmusic.fork.spotifyapp.SyncState
import org.simpmusic.fork.spotifyapp.SyncState.ConnectTrouble
import org.simpmusic.fork.spotifyapp.lists.orTrouble
import org.simpmusic.fork.spotifyapp.store.SavedSync
import java.io.IOException

/** Connects, previews, switches and runs the two-way sync, and keeps its last report. */
class SyncKeeper(
    private val account: DeveloperAccount,
    private val youtube: YouTubeAccount,
    private val sync: TwoWaySync,
    private val store: SavedSync,
    private val scope: CoroutineScope,
    private val browser: BrowserAnswer = BrowserAnswer(),
    private val now: () -> Long = System::currentTimeMillis,
) : SpotifySync {
    private val spotify = DeveloperApi(account)
    private val _state = MutableStateFlow(SyncState())
    override val state: StateFlow<SyncState> = _state
    override val redirectAddress = ConnectionRequest.REDIRECT

    private var connecting: Job? = null

    /** The last choice whose effect the user could see. */
    @Volatile
    private var previewed: SyncChoice? = null

    override fun isClientId(text: String) = ConnectionRequest.isClientId(text)

    override suspend fun refresh() {
        val connection = account.connection()
        val choice = sync.settings().choice()
        val report = store.report()
        _state.update { it.copy(account = connection?.userName, connectionEnded = connection?.ended == true, choice = choice, report = report) }
    }

    override fun connect(clientId: String, page: String, openBrowser: (String) -> Unit) {
        if (!isClientId(clientId)) return
        val before = connecting
        connecting = scope.launch {
            before?.cancel()
            before?.join() // it holds the port
            _state.update { it.copy(connecting = true, connectTrouble = null) }
            var trouble: ConnectTrouble? = null
            try {
                trouble = connectNow(ConnectionRequest.create(clientId), page, openBrowser)
            } finally {
                _state.update { it.copy(connecting = false, connectTrouble = trouble) }
            }
            refresh()
        }
    }

    private suspend fun connectNow(request: ConnectionRequest, page: String, openBrowser: (String) -> Unit): ConnectTrouble? {
        val answer = try {
            // A browser window that was closed never answers, and waiting holds the port.
            withTimeoutOrNull(ANSWER_WITHIN_MS) { browser.await(request, page) { openBrowser(request.address) } }
        } catch (_: IOException) {
            return ConnectTrouble.PortTaken
        } ?: return ConnectTrouble.Failed
        if (answer !is ConnectionRequest.Answer.Code) return ConnectTrouble.Refused
        return try {
            account.connect(request, answer.code)
            sync.connected()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "not connected: ${e.javaClass.simpleName}")
            ConnectTrouble.Failed
        }
    }

    override fun stopConnecting() {
        connecting?.cancel()
    }

    override fun disconnect() = work {
        switchOff()
        account.disconnect()
    }

    override suspend fun playlists(): PlaylistsToSync = orTrouble {
        val user = account.connection()?.userId
        PlaylistsToSync(
            onSpotify = spotify.playlists().whole().filter { it.ownerId == user || it.collaborative }.map { NamedPlaylist(it.id, it.name) },
            onYouTube = youtube.playlists().whole().map { NamedPlaylist(it.id, it.name) },
        )
    }

    override suspend fun preview(choice: SyncChoice): SyncForecast = orTrouble {
        val likes = if (choice.likes) {
            sync.previewLikes()?.let { SyncForecast.Likes.Count(it.onBoth, it.onlySpotify, it.onlyYouTube) } ?: SyncForecast.Likes.Unreadable
        } else {
            null
        }
        val lists = if (choice.copy(likes = false).any) forecast(choice, playlists(), store.pairs()) else SyncForecast()
        previewed = choice
        lists.copy(likes = likes)
    }

    override suspend fun turnOn(choice: SyncChoice): Boolean {
        if (!choice.any || choice != previewed) return false
        sync.choose(choice.likes, PlaylistChoice(choice.allPlaylists, choice.spotifyIds, choice.youtubeIds), choice.removals)
        refresh()
        return true
    }

    override fun turnOff() = work { switchOff() }

    private suspend fun switchOff() = sync.choose(likes = false, playlists = PlaylistChoice(), carryRemovals = false)

    override fun syncNow() = work { run() }

    override fun allowRemovals(listId: String) = work { run(setOf(listId)) }

    override fun startOver() = work { sync.startOver() }

    /** One sync, also the scheduled ones. */
    suspend fun run(allowed: Set<String> = emptySet()) {
        _state.update { it.copy(running = true) }
        try {
            sync.run(allowed).report(now())?.let { store.save(it) }
        } finally {
            _state.update { it.copy(running = false) }
        }
        refresh()
    }

    private fun work(what: suspend () -> Unit) {
        scope.launch {
            try {
                what()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(TAG, "stopped: ${e.javaClass.simpleName}")
            }
            refresh()
        }
    }

    /** For choosing and previewing, a list with holes would be a wrong answer. */
    private fun <T> Listing<T>.whole(): List<T> = if (complete) items else throw IOException("not the whole list")

    private fun SyncSettings.choice() = SyncChoice(likes, playlists.all, playlists.spotifyIds, playlists.youtubeIds, carryRemovals)

    private companion object {
        const val TAG = "SpotifySync"
        const val ANSWER_WITHIN_MS = 10 * 60_000L
    }
}
