/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

/** How loud the user's own songs are, for "Normalize volume": YouTube says nothing of those. */
interface OwnLoudness {
    /** Of own song [id], in the terms of YouTube's `loudnessDb`. Null when nobody measured it, or its source doesn't answer. */
    suspend fun loudnessDb(id: String): Float?
}
