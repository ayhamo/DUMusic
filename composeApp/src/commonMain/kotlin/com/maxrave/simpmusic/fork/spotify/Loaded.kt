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
package com.maxrave.simpmusic.fork.spotify

import kotlinx.coroutines.CancellationException
import org.simpmusic.fork.spotifyapp.SpotifyTrouble

/** Something a page asks for. */
internal sealed interface Loaded<out T> {
    data object Loading : Loaded<Nothing>

    data class Here<T>(
        val value: T,
    ) : Loaded<T>

    data class Failed(
        val kind: SpotifyTrouble.Kind,
    ) : Loaded<Nothing>
}

internal suspend fun <T> load(ask: suspend () -> T): Loaded<T> =
    try {
        Loaded.Here(ask())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Loaded.Failed((e as? SpotifyTrouble)?.kind ?: SpotifyTrouble.Kind.Other)
    }
