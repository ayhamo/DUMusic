/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork.addons

import com.maxrave.domain.data.model.metadata.Line
import kotlinx.coroutines.flow.StateFlow

/** Saves an addon's lossless copy of a song as a normal file. Not registered where addons aren't offered. */
interface AddonDownloads {
    /** Whether an addon is on that allows it. */
    val offered: StateFlow<Boolean>

    /** The last one asked for, until the app closes. */
    val state: StateFlow<SavingSong?>

    /** One at a time. On mobile data the first call only answers [SavingSong.AskMobileData]; the next one goes on. */
    fun save(song: SongToSave)

    fun cancel()
}

/** @param folder where the file goes, an absolute path. */
data class SongToSave(
    val videoId: String,
    val title: String,
    val artists: List<String>,
    val album: String?,
    val durationSec: Double?,
    val coverUrl: String?,
    val lyrics: List<Line>?,
    val folder: String,
    /** True where YouTube Music shows its E, null where it doesn't. */
    val explicit: Boolean? = null,
)

sealed interface SavingSong {
    val videoId: String

    data class AskMobileData(override val videoId: String) : SavingSong

    data class Looking(override val videoId: String) : SavingSong

    /** @param percent null while the size isn't known. */
    data class Loading(override val videoId: String, val percent: Int?) : SavingSong

    data class Done(override val videoId: String, val fileName: String) : SavingSong

    data class Failed(override val videoId: String, val why: SaveFailure) : SavingSong
}

enum class SaveFailure { NO_LOSSLESS_COPY, LIMIT_REACHED, NETWORK, DISK }
