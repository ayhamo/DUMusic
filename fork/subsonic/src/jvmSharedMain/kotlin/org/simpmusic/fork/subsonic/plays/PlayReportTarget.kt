package org.simpmusic.fork.subsonic.plays

/** Where [PlayReportQueue] sends plays. */
interface PlayReportTarget {
    /** Names the account on its server, without any secret. */
    val account: String

    suspend fun report(play: PlayReport)

    /** Whether the server already has [play], asked when an earlier try got no clear answer. */
    suspend fun hasCounted(play: PlayReport): Boolean
}
