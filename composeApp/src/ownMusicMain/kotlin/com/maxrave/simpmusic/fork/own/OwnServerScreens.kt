/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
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
