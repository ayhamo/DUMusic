/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import DatabaseDao
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.ktorext.getEngine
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
import org.simpmusic.fork.spotifyapp.links.PublicLinks
import org.simpmusic.fork.spotifyapp.links.PublicPages
import org.simpmusic.fork.spotifyapp.links.PublicWeb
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
import org.simpmusic.fork.spotifyapp.youtube.MusicPageSearch
import org.simpmusic.fork.spotifyapp.youtube.MusicSearch
import org.simpmusic.fork.spotifyapp.youtube.SignedInYouTube

/** Lives as long as the app: imports and syncs go on when their screen is left. */
internal val SpotifyScope = named("spotify")

/** What Android and the PC do differently. */
internal expect val platformModule: Module

actual val spotifyAppModule: Module = module {
    includes(platformModule)
    single { SpotifyOptions(get()) }
    // The app's own engine, for the proxy, Secure DNS and "Downloaded music only"
    single { SpotifyHttp(getEngine().create()) }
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
    single<MusicLinks> {
        PublicLinks(PublicPages(PublicWeb()::ask), get(), MusicPageSearch(get())) { id, onCut ->
            if (get<SpotifyOptions>().signedIn.first()) get<SpotifyLibrary>().songs(id) { onCut() } else null
        }
    }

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
