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

import DatabaseDao
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.spotify.Spotify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import org.koin.core.module.Module
import org.koin.core.qualifier.named
import org.koin.dsl.bind
import org.koin.dsl.module
import org.simpmusic.fork.spotify.JobScheduler
import org.simpmusic.fork.spotify.SpotifyJob
import org.simpmusic.fork.spotify.developer.DeveloperAccount
import org.simpmusic.fork.spotify.http.SpotifyHttp
import org.simpmusic.fork.spotify.match.MatchStore
import org.simpmusic.fork.spotify.match.SongMatcher
import org.simpmusic.fork.spotify.match.YouTubeSearch
import org.simpmusic.fork.spotify.sync.TwoWaySync
import org.simpmusic.fork.spotify.sync.YouTubeAccount
import org.simpmusic.fork.spotify.web.MadeForYou
import org.simpmusic.fork.spotify.web.SpotifyLibrary
import org.simpmusic.fork.spotify.web.WebPlayer
import org.simpmusic.fork.spotify.web.WebSignIn
import org.simpmusic.fork.spotifyapp.history.HistoryKeeper
import org.simpmusic.fork.spotifyapp.history.Statistics
import org.simpmusic.fork.spotifyapp.jobs.Jobs
import org.simpmusic.fork.spotifyapp.lists.PlayableLists
import org.simpmusic.fork.spotifyapp.signin.SavedConnection
import org.simpmusic.fork.spotifyapp.signin.SavedWebSignIn
import org.simpmusic.fork.spotifyapp.store.Notes
import org.simpmusic.fork.spotifyapp.store.SavedMatches
import org.simpmusic.fork.spotifyapp.store.SavedPlays
import org.simpmusic.fork.spotifyapp.store.SavedSync
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase
import org.simpmusic.fork.spotifyapp.sync.SyncKeeper
import org.simpmusic.fork.spotifyapp.youtube.LibraryAccount
import org.simpmusic.fork.spotifyapp.youtube.MusicSearch
import org.simpmusic.fork.spotifyapp.youtube.SignedInYouTube

/** Lives as long as the app: imports and syncs go on when their screen is left. */
internal val SpotifyScope = named("spotify")

/** What Android and the PC do differently. */
internal expect val platformModule: Module

actual val spotifyAppModule: Module = module {
    includes(platformModule)
    single { SpotifyOptions(get()) }
    single { SpotifyHttp() }
    single<WebSignIn> {
        val spotify = get<Spotify>()
        SavedWebSignIn(get(), spotify::getPersonalTokenWithTotp, spotify::getClientToken)
    }
    single { WebPlayer(get(), get()) }
    single { SpotifyLibrary(get()) }
    single { MadeForYou(get(), get()) }

    single<MatchStore> { SavedMatches(get<SpotifyDatabase>()) }
    single<YouTubeSearch> { MusicSearch(get()) }
    single { SongMatcher(get(), get()) }
    single<SpotifyLists> { PlayableLists(get(), get(), get(), get(), get<HistoryKeeper>()::choose) }

    single(SpotifyScope) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single {
        Jobs(get()) { job ->
            when (job) {
                SpotifyJob.PlaceHistory -> get<HistoryKeeper>().place()
                SpotifyJob.Sync -> get<SyncKeeper>().run()
            }
        }
    } bind JobScheduler::class
    single { SavedPlays(get()) }
    single { Statistics(get(), get()) }
    single { HistoryKeeper(get(), get(), get(), get(), get(), get(SpotifyScope)) } bind SpotifyHistory::class

    single { DeveloperAccount(get(), SavedConnection(get())) }
    single<YouTubeAccount> {
        val settings = get<DataStoreManager>()
        val accounts = get<DatabaseDao>()
        LibraryAccount(SignedInYouTube(get()), {
            val signedIn = settings.loggedIn.first() == DataStoreManager.TRUE
            accounts.getUsedGoogleAccount()?.takeIf { signedIn }?.let { "${it.email} ${it.pageId.orEmpty()}".trim() }?.ifEmpty { null }
        })
    }
    single { SavedSync(Notes(get())) }
    single { TwoWaySync(get(), get(), get(), get<SavedSync>(), get()) }
    single { SyncKeeper(get(), get(), get(), get(), get(SpotifyScope)) } bind SpotifySync::class
}
