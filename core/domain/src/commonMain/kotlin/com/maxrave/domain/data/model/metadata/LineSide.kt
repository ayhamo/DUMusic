/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.data.model.metadata

import kotlinx.serialization.Serializable

/** Where a duet's line stands. Saved by name inside the lyrics' JSON; never rename one. */
@Serializable
enum class LineSide {
    LEFT,
    RIGHT,

    /** Everyone together. */
    CENTER,
}
