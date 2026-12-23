package org.simpmusic.fork.spotifyapp

import org.koin.core.module.Module
import org.koin.dsl.module

actual val spotifyAppModule: Module = module { single { SpotifyOptions(get()) } }
