/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

import com.maxrave.domain.data.entities.SongEntity
import kotlinx.coroutines.flow.Flow

/** The user's own songs that play without a network: the device's files and what is kept offline. */
interface OwnOnDevice {
    /** The kept songs; the device's own files aren't in it. Emits again when one comes or goes. */
    val kept: Flow<List<SongEntity>>

    /** Emits at the start and again when a kept song comes or goes; carries nothing. */
    val changes: Flow<Unit>

    /** Song [id], or null when it isn't on this device. */
    suspend fun find(id: String): SongEntity?

    /** Takes a kept song off this device. */
    suspend fun remove(id: String)
}
