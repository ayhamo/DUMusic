/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.plays

/** Where waiting plays are kept between app starts. [PlayReportQueue] never calls it twice at the same time. */
interface PlayReportStore {
    suspend fun load(): List<PlayReport>

    /** Replaces everything kept with [plays]. */
    suspend fun save(plays: List<PlayReport>)
}
