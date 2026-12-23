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
import org.simpmusic.fork.subsonic.json.BlankAsNull
import org.simpmusic.fork.subsonic.json.RowsSerializer

@Serializable
data class Playlist(
    val id: String,
    val name: String,
    /** Exactly as kept, blank or not: the queue handoff stores data here. */
    val comment: String? = null,
    @Serializable(BlankAsNull::class) val owner: String? = null,
    val public: Boolean = false,
    /** Someone else's, or a smart playlist: its songs can't be changed. Null when the server doesn't say. */
    val readonly: Boolean? = null,
    val songCount: Int? = null,
    val duration: Int? = null,
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
    @Serializable(BlankAsNull::class) val changed: String? = null,
)

/** A playlist with its songs, in its own order. */
@Serializable
data class PlaylistWithSongs(
    val id: String,
    val name: String,
    val comment: String? = null,
    @Serializable(BlankAsNull::class) val owner: String? = null,
    val public: Boolean = false,
    val readonly: Boolean? = null,
    /** Can be more than [songs]: those whose files the server doesn't find now may be left out. */
    val songCount: Int? = null,
    val duration: Int? = null,
    @Serializable(BlankAsNull::class) val coverArt: String? = null,
    @Serializable(BlankAsNull::class) val changed: String? = null,
    @SerialName("entry") @Serializable(RowsSerializer::class) val songs: List<Song> = emptyList(),
)
