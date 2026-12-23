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
