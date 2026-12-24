/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.data.fork

import androidx.datastore.core.DataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Reads the store once, away from the calling thread, before anyone else gets it.
 *
 * DataStore's first read holds a lock until its reader is running again. When that reader lives on the
 * main thread (car lights) and the main thread then blocks for a setting of its own (the song cache),
 * each waits for the other and the app never starts. After one finished read that lock is not taken again.
 * A file that can't be read fails here in silence, and again for whoever reads it next.
 */
internal fun <T> DataStore<T>.readOnce(): DataStore<T> =
    also { store -> runBlocking(Dispatchers.IO) { runCatching { store.data.first() } } }
