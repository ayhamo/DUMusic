/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable

@Composable
actual fun OwnSongMenu(
    videoId: String,
    onDone: () -> Unit,
) = Unit

@Composable
actual fun ownSongHasRadio(videoId: String): Boolean = false
