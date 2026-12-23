/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import org.koin.core.module.Module

/** Everything Spotify for Koin. [SpotifyLists] and the others are missing on iOS, where the screens then stay away. */
expect val spotifyAppModule: Module
