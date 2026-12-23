/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.runtime.Composable

/** Returns a function that lets the user pick one or more files. [onPicked] gets content addresses on Android and paths on the PC. */
@Composable
internal expect fun historyFilePicker(onPicked: (List<String>) -> Unit): () -> Unit
