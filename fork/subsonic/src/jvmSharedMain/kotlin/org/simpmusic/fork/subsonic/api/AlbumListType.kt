package org.simpmusic.fork.subsonic.api

import org.simpmusic.fork.subsonic.http.Param
import org.simpmusic.fork.subsonic.http.params

/** The orders and filters `getAlbumList2` knows. */
sealed class AlbumListType(internal val name: String, internal val params: List<Param> = emptyList()) {
    data object Random : AlbumListType("random")

    /** Added last. */
    data object Newest : AlbumListType("newest")

    /** Rated best. */
    data object Highest : AlbumListType("highest")

    /** Played most. */
    data object Frequent : AlbumListType("frequent")

    /** Played last. */
    data object Recent : AlbumListType("recent")

    data object ByName : AlbumListType("alphabeticalByName")

    data object ByArtist : AlbumListType("alphabeticalByArtist")

    data object Starred : AlbumListType("starred")

    /** Newest first when [from] is the later year. */
    data class ByYear(val from: Int, val to: Int) : AlbumListType("byYear", params("fromYear" to from, "toYear" to to))

    data class ByGenre(val genre: String) : AlbumListType("byGenre", params("genre" to genre))
}
