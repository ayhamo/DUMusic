package org.simpmusic.fork.spotifyapp

import org.koin.core.module.Module

/** Everything Spotify for Koin. [SpotifyLists] and the others are missing on iOS, where the screens then stay away. */
expect val spotifyAppModule: Module
