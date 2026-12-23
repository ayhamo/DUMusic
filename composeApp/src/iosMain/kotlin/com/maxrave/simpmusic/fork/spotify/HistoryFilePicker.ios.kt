/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.spotify

import androidx.compose.runtime.Composable

/** Nothing on iOS reads Spotify, so no screen asks for files there. */
@Composable
internal actual fun historyFilePicker(onPicked: (List<String>) -> Unit): () -> Unit = {}
