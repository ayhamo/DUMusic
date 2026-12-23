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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.simpmusic.fork.spotify.DAY_MS
import org.simpmusic.fork.spotify.HOUR_MS
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.Time
import org.simpmusic.fork.spotify.developer.DeveloperAccount
import org.simpmusic.fork.spotify.developer.DeveloperApi
import org.simpmusic.fork.spotify.http.SpotifyException
import org.simpmusic.fork.spotify.match.SongMatcher

/** What a run did, or why it did nothing. */
data class SyncRun(val lists: List<ListReport> = emptyList(), val problem: SyncProblem? = null)

sealed interface SyncProblem {
    data object Off : SyncProblem

    /** Connect to Spotify (again). */
    data object NotConnected : SyncProblem

    data object NotSignedInToYouTube : SyncProblem

    /** The memory belongs to another account. Switch back, or call [TwoWaySync.startOver]. */
    data class OtherAccount(val side: Side) : SyncProblem

    data class Paused(val untilMs: Long) : SyncProblem

    data class Failed(val message: String) : SyncProblem
}

/** Ends a run whose settings or accounts changed under it. Not an IOException, so that nobody takes it for a failed list. */
internal class RunStopped(val problem: SyncProblem?) : Exception("the settings or the account changed")

/** Not about one list or song: nothing more may be asked or changed in this run. */
internal val Exception.stopsRun: Boolean
    get() = this is CancellationException || this is RunStopped || this is SpotifyException.RateLimited ||
        this is SpotifyException.AccessTaken || this is SpotifyException.NotSignedIn

/** Copies likes and playlists both ways between Spotify and YouTube Music. Off until the user turns it on. */
class TwoWaySync(
    private val account: DeveloperAccount,
    private val youtube: YouTubeAccount,
    matcher: SongMatcher,
    private val store: SyncStore,
    private val scheduler: JobScheduler,
    private val time: Time = Time(),
    limits: SyncLimits = SyncLimits(),
) {
    private val spotify = DeveloperApi(account)
    private val songs = ListSync(store, matcher, SpotifyFinder(spotify, time), time, limits)
    private val playlists = PlaylistSync(spotify, youtube, store, songs, time)
    private val running = Mutex()
    private val editing = Mutex()

    suspend fun settings(): SyncSettings = store.settings()

    /** The user's switches. */
    suspend fun choose(likes: Boolean, playlists: PlaylistChoice, carryRemovals: Boolean) {
        val chosen = edit { it.copy(likes = likes, playlists = playlists, carryRemovals = carryRemovals) }
        if (chosen.isOn) scheduler.runAt(SpotifyJob.Sync, maxOf(time.now(), chosen.pausedUntilMs)) else scheduler.cancel(SpotifyJob.Sync)
    }

    /** What syncing liked songs would copy. Null when one of the lists can't be read whole. */
    suspend fun previewLikes(): SyncPreview? = songs.preview(LikedSongs(spotify, youtube))

    /** Forgets what was synced, for other accounts. Playlists and likes stay as they are on both services. */
    suspend fun startOver() = running.withLock {
        store.forgetLists()
        edit { it.copy(spotifyUser = null, youtubeChannel = null, failures = 0, pausedUntilMs = 0) }
        schedule(time.now())
    }

    /** To call once Spotify is connected (again): what waited for that goes on. */
    suspend fun connected() = schedule(maxOf(time.now(), store.settings().pausedUntilMs))

    /** One run. [allowManyRemovals]: the lists whose [ListReport.heldRemovals] the user confirmed. */
    suspend fun run(allowManyRemovals: Set<String> = emptySet()): SyncRun = running.withLock {
        val settings = store.settings()
        problemBefore(settings)?.let { return@withLock SyncRun(problem = it) }
        val accounts = store.settings() // with both accounts filled in
        val goOn: suspend () -> Unit = { stopIfChanged(settings, accounts) }
        val done = ArrayList<ListReport>()
        try {
            var failure: Exception? = null
            if (settings.likes) {
                try {
                    done += songs.run(LikedSongs(spotify, youtube), settings.carryRemovals, SyncStore.LIKED_SONGS in allowManyRemovals, goOn)
                } catch (e: Exception) {
                    if (e.stopsRun) throw e
                    failure = e // the playlists still get their turn
                }
            }
            if (settings.playlists.any) {
                val user = account.connection()?.userId ?: throw SpotifyException.NotSignedIn()
                done += playlists.run(settings.playlists, user, settings.carryRemovals, allowManyRemovals, goOn)
            }
            failure?.let { throw it }
            goOn() // a new choice has planned its own run
            edit { it.copy(failures = 0, pausedUntilMs = 0, lastRunMs = time.now()) }
            schedule(time.now() + if (done.any { it.unfinished }) SOON_MS else USUALLY_MS)
            SyncRun(done)
        } catch (e: CancellationException) {
            throw e
        } catch (e: RunStopped) {
            if (e.problem != null) schedule(time.now() + DAY_MS)
            SyncRun(done, e.problem)
        } catch (e: Exception) {
            SyncRun(done, problemAfter(e))
        }
    }

    /** Throws [RunStopped] when the user has switched something, or either account isn't the one the run began with. */
    private suspend fun stopIfChanged(chosen: SyncSettings, accounts: SyncSettings) {
        val now = store.settings()
        if (!now.isOn) throw RunStopped(SyncProblem.Off)
        if (now.likes != chosen.likes || now.playlists != chosen.playlists || now.carryRemovals != chosen.carryRemovals) throw RunStopped(null)
        val connection = account.connection()?.takeUnless { it.ended } ?: throw RunStopped(SyncProblem.NotConnected)
        if (connection.userId != accounts.spotifyUser) throw RunStopped(SyncProblem.OtherAccount(Side.Spotify))
        val channel = youtube.channel() ?: throw RunStopped(SyncProblem.NotSignedInToYouTube)
        if (channel != accounts.youtubeChannel) throw RunStopped(SyncProblem.OtherAccount(Side.YouTube))
    }

    /** What the user has to put right is looked at again every day. */
    private suspend fun waitForUser(problem: SyncProblem): SyncProblem = problem.also { schedule(time.now() + DAY_MS) }

    private suspend fun problemBefore(settings: SyncSettings): SyncProblem? {
        if (!settings.isOn) return SyncProblem.Off
        if (settings.pausedUntilMs > time.now()) {
            schedule(settings.pausedUntilMs)
            return SyncProblem.Paused(settings.pausedUntilMs)
        }
        val connection = account.connection()?.takeUnless { it.ended } ?: return waitForUser(SyncProblem.NotConnected)
        val channel = try {
            youtube.channel()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return problemAfter(e)
        } ?: return waitForUser(SyncProblem.NotSignedInToYouTube)
        if (settings.spotifyUser != null && settings.spotifyUser != connection.userId) return waitForUser(SyncProblem.OtherAccount(Side.Spotify))
        if (settings.youtubeChannel != null && settings.youtubeChannel != channel) return waitForUser(SyncProblem.OtherAccount(Side.YouTube))
        edit { it.copy(spotifyUser = connection.userId, youtubeChannel = channel) }
        return null
    }

    /** Pauses for as long as Spotify asked, and for a day after [MOST_FAILURES] failed runs in a row. */
    private suspend fun problemAfter(e: Exception): SyncProblem {
        if (e is SpotifyException.AccessTaken || e is SpotifyException.NotSignedIn) return waitForUser(SyncProblem.NotConnected)
        val pausedUntil = when {
            e is SpotifyException.RateLimited -> e.untilMs
            store.settings().failures + 1 >= MOST_FAILURES -> time.now() + DAY_MS
            else -> 0
        }
        edit {
            it.copy(failures = if (pausedUntil > 0) 0 else it.failures + 1, pausedUntilMs = pausedUntil)
        }
        schedule(if (pausedUntil > 0) pausedUntil else time.now() + SOON_MS)
        return if (pausedUntil > 0) SyncProblem.Paused(pausedUntil) else SyncProblem.Failed(e.message ?: e.javaClass.simpleName)
    }

    private suspend fun edit(change: (SyncSettings) -> SyncSettings): SyncSettings =
        editing.withLock { change(store.settings()).also { store.save(it) } }

    private suspend fun schedule(timeMs: Long) {
        if (store.settings().isOn) scheduler.runAt(SpotifyJob.Sync, timeMs)
    }

    private companion object {
        const val MOST_FAILURES = 5
        const val SOON_MS = HOUR_MS
        const val USUALLY_MS = 20 * HOUR_MS
    }
}
