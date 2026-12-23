/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.addons

import androidx.compose.runtime.Composable

/**
 * What a tap calls before a file is written into Downloads; [onAnswer] says whether it may be. Only Android 10 and
 * older ask the user. Images need less there (`SaveImagePermission`): they go through the system's media store.
 */
@Composable
internal expect fun rememberSavePermission(onAnswer: (granted: Boolean) -> Unit): () -> Unit
