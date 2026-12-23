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
package org.simpmusic.fork.addons.resolve

/** Rows a player refused after they had won: not opened again for that song (rulebook §8.1.4). */
internal class RefusedRows {
    private val songs = object : LinkedHashMap<String, MutableSet<Pair<String, String>>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, MutableSet<Pair<String, String>>>?) = size > SONGS
    }

    @Synchronized
    fun add(songId: String, addonId: String, rowId: String) {
        songs.getOrPut(songId) { mutableSetOf() } += addonId to rowId
    }

    @Synchronized
    fun has(songId: String, addonId: String, rowId: String) = songs[songId]?.contains(addonId to rowId) == true

    /** Whether the addon had a row refused for this song. */
    @Synchronized
    fun any(songId: String, addonId: String) = songs[songId].orEmpty().any { it.first == addonId }

    /** Each one was opened, and maybe downloaded: after a few the song stays YouTube's. */
    @Synchronized
    fun enough(songId: String) = (songs[songId]?.size ?: 0) > NEXT_ROWS

    @Synchronized
    fun forget(songId: String) {
        songs.remove(songId)
    }

    private companion object {
        const val SONGS = 200
        /** Rows opened after the first one. */
        const val NEXT_ROWS = 4
    }
}
