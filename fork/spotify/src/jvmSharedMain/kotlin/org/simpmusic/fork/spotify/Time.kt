/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotify

import kotlinx.coroutines.delay

/** The clock and the waiting, together so that tests can run days in a moment. */
class Time(
    val now: () -> Long = System::currentTimeMillis,
    val pause: suspend (Long) -> Unit = { delay(it) },
)

const val MINUTE_MS = 60_000L
const val HOUR_MS = 60 * MINUTE_MS
const val DAY_MS = 24 * HOUR_MS
