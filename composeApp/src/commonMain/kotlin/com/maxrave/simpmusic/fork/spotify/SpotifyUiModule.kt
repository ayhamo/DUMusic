/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.spotify

import com.maxrave.simpmusic.fork.links.MusicLinkViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import org.simpmusic.fork.spotifyapp.spotifyAppModule

val spotifyUiModule =
    module {
        includes(spotifyAppModule)
        viewModel { SpotifyListsViewModel(get(), getKoin().getOrNull()) }
        viewModel { MadeForYouViewModel(get(), getKoin().getOrNull()) }
        viewModel { params -> SpotifyListViewModel(params.get(), get(), get()) }
        viewModel { params -> MusicLinkViewModel(params.get(), get()) }
        viewModel { CorrectMatchViewModel(get()) }
        viewModel { SpotifyHistoryViewModel(get()) }
        viewModel { SpotifySyncViewModel(get()) }
    }
