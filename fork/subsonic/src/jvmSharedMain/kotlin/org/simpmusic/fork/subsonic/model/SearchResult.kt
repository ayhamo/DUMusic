/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.simpmusic.fork.subsonic.json.RowsSerializer

/** Artists, albums and songs: what a search found, or what is starred. */
@Serializable
data class SearchResult(
    @SerialName("artist") @Serializable(RowsSerializer::class) val artists: List<Artist> = emptyList(),
    @SerialName("album") @Serializable(RowsSerializer::class) val albums: List<Album> = emptyList(),
    @SerialName("song") @Serializable(RowsSerializer::class) val songs: List<Song> = emptyList(),
)
