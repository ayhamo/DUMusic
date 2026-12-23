/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
