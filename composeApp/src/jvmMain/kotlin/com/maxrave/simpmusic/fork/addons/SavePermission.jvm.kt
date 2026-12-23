/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.addons

import androidx.compose.runtime.Composable

@Composable
internal actual fun rememberSavePermission(onAnswer: (granted: Boolean) -> Unit): () -> Unit = { onAnswer(true) }
