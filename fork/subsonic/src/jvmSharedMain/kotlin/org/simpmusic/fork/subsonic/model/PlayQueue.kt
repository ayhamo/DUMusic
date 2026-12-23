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

/** The queue an account last saved. It holds server songs only. */
@Serializable
data class PlayQueue(
    @SerialName("entry") @Serializable(RowsSerializer::class) val songs: List<Song> = emptyList(),
    /** The id of the song that was playing. */
    @Serializable(BlankAsNull::class) val current: String? = null,
    @SerialName("position") val positionMs: Long = 0,
    @Serializable(BlankAsNull::class) val changed: String? = null,
    /** The name of the app that saved it. */
    @Serializable(BlankAsNull::class) val changedBy: String? = null,
)

/** A place inside a song, one per song and account. */
@Serializable
data class Bookmark(
    @SerialName("entry") val song: Song,
    @SerialName("position") val positionMs: Long = 0,
    @Serializable(BlankAsNull::class) val comment: String? = null,
    @Serializable(BlankAsNull::class) val changed: String? = null,
)
