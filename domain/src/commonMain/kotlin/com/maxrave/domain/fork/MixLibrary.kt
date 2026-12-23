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

/** The transitions the user made or imported, one per pair of songs. iOS has none. */
interface MixLibrary {
    /** Reads a mix file, or a Spotify mix export. Nothing is saved yet. */
    fun read(text: String): MixImport

    /** Saves [file]'s mixes; the ones that would change a saved mix only with [replace]. */
    fun save(file: MixImport, replace: Boolean)

    /** All saved mixes as a file, or null when there are none. [names]: a song's title and artist. */
    suspend fun export(names: suspend (videoId: String) -> Pair<String, String>?): String?

    companion object {
        var instance: MixLibrary? = null
    }
}

class MixImport(
    /** Why nothing can be imported. */
    val refused: String?,
    /** How many mixes are new, and how many are saved like this already. */
    val new: Int,
    val same: Int,
    /** Saved mixes this file would change, each with what changes. */
    val changes: List<String>,
    /** Mixes left out, and what didn't carry over. */
    val notes: List<String>,
    /** The songs to play, in the file's order. */
    val songs: List<MixSong>,
    val name: String?,
    /** For the library that read it. */
    val file: Any?,
)

class MixSong(val videoId: String, val title: String?, val artist: String?)
