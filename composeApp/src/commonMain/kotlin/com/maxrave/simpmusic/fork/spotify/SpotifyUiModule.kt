package com.maxrave.simpmusic.fork.spotify

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.simpmusic.fork.spotifyapp.spotifyAppModule

val spotifyUiModule =
    module {
        includes(spotifyAppModule)
        viewModel { SpotifyListsViewModel(get(), getKoin().getOrNull()) }
        viewModel { MadeForYouViewModel(get(), getKoin().getOrNull()) }
        viewModel { params -> SpotifyListViewModel(params.get(), get()) }
        viewModel { CorrectMatchViewModel(get()) }
        viewModel { SpotifyHistoryViewModel(get()) }
        viewModel { SpotifySyncViewModel(get()) }
    }
