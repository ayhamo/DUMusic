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
data class Artist(
    val id: String,
    val name: String,
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
    val albumCount: Int? = null,
    @Serializable(BlankAsNull::class) val starred: String? = null,
    val userRating: Int? = null,
)

/** An artist as a song or album credits them. */
@Serializable
data class ArtistRef(val id: String, val name: String)

@Serializable
data class ArtistWithAlbums(
    val id: String,
    val name: String,
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
    @Serializable(BlankAsNull::class) val starred: String? = null,
    val userRating: Int? = null,
    @SerialName("album") @Serializable(RowsSerializer::class) val albums: List<Album> = emptyList(),
)

/** What Last.fm and the like say about an artist, when the server has such a source. */
@Serializable
data class ArtistInfo(
    @Serializable(BlankAsNull::class) val biography: String? = null,
    @Serializable(BlankAsNull::class) val musicBrainzId: String? = null,
    @Serializable(BlankAsNull::class) val lastFmUrl: String? = null,
    @Serializable(BlankAsNull::class) val smallImageUrl: String? = null,
    @Serializable(BlankAsNull::class) val mediumImageUrl: String? = null,
    @Serializable(BlankAsNull::class) val largeImageUrl: String? = null,
    @SerialName("similarArtist") @Serializable(RowsSerializer::class) val similarArtists: List<Artist> = emptyList(),
)
