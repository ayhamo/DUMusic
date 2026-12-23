package com.maxrave.simpmusic.fork.own

import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Screens for what the user's servers know and keep: song info and playlists. */
internal val ownServerScreensModule: Module =
    module {
        viewModel { OwnSongInfoViewModel(get()) }
        viewModel { OwnAddToPlaylistViewModel(get(), get()) }
    }
