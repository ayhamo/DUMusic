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
package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.simpmusic.fork.subsonic.json.BlankAsNull
import org.simpmusic.fork.subsonic.json.RowsSerializer

@Serializable
data class Album(
    val id: String,
    val name: String,
    @Serializable(BlankAsNull::class) val artist: String? = null,
    @Serializable(BlankAsNull::class) val artistId: String? = null,
    @Serializable(RowsSerializer::class) val artists: List<ArtistRef> = emptyList(),
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
    val songCount: Int? = null,
    val duration: Int? = null,
    val playCount: Long? = null,
    @Serializable(BlankAsNull::class) val created: String? = null,
    @Serializable(BlankAsNull::class) val starred: String? = null,
    val userRating: Int? = null,
    val year: Int? = null,
    @Serializable(BlankAsNull::class) val genre: String? = null,
)

/** An album with its songs in the server's order (disc, then track). */
@Serializable
data class AlbumWithSongs(
    val id: String,
    val name: String,
    @Serializable(BlankAsNull::class) val artist: String? = null,
    @Serializable(BlankAsNull::class) val artistId: String? = null,
    @Serializable(RowsSerializer::class) val artists: List<ArtistRef> = emptyList(),
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
    val duration: Int? = null,
    @Serializable(BlankAsNull::class) val starred: String? = null,
    val userRating: Int? = null,
    val year: Int? = null,
    @Serializable(BlankAsNull::class) val genre: String? = null,
    val originalReleaseDate: ReleaseDate? = null,
    val releaseDate: ReleaseDate? = null,
    /** What the server counts; more than [songs] when it left some out. */
    val songCount: Int? = null,
    @SerialName("song") @Serializable(RowsSerializer::class) val songs: List<Song> = emptyList(),
) {
    /** `2014-11-03`, or as much of it as is known; the original release before a reissue. */
    val released: String? get() = originalReleaseDate?.text ?: releaseDate?.text
}

/** A date any part of which may be missing; Navidrome sends `{}` for none at all. */
@Serializable
data class ReleaseDate(val year: Int? = null, val month: Int? = null, val day: Int? = null) {
    internal val text: String?
        get() = year?.let { listOfNotNull(it, month, day.takeIf { month != null }) }
            ?.joinToString("-") { it.toString().padStart(2, '0') }
}
