package org.simpmusic.fork.subsonic.plays

/** Where waiting plays are kept between app starts. [PlayReportQueue] never calls it twice at the same time. */
interface PlayReportStore {
    suspend fun load(): List<PlayReport>

    /** Replaces everything kept with [plays]. */
    suspend fun save(plays: List<PlayReport>)
}
