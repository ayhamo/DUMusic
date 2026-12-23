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
