/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable

/** Rows of a song's menu that only the user's own songs have. [onDone] closes the menu. Empty for YouTube's songs. */
@Composable
expect fun OwnSongMenu(
    videoId: String,
    onDone: () -> Unit,
)

/** Whether the source of this own song can start a radio from it. */
@Composable
expect fun ownSongHasRadio(videoId: String): Boolean
