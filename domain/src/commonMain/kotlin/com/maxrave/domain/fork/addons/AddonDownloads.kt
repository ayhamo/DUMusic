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
