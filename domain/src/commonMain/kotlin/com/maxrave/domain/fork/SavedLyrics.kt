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
package com.maxrave.domain.fork

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** The synced lyrics saved on this device, so that a mix knows where a song is sung. Nothing is fetched for it. */
object SavedLyrics {
    /** A song's lines, null without synced lyrics. Set by the lyrics repository. */
    var read: (suspend (videoId: String) -> List<SavedLine>?)? = null

    /** Goes up when lyrics are saved. */
    val changes = MutableStateFlow(0)

    fun saved() = changes.update { it + 1 }
}

/** [words] as saved: with a `<mm:ss.xx>` before each word where the words are timed. */
class SavedLine(val startMs: Long, val endMs: Long?, val words: String)
