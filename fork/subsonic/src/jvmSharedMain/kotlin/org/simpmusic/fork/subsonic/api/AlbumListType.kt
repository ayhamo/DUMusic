/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */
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
