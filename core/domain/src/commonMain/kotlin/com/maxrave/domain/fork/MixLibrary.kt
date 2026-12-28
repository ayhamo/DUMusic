/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.domain.fork

/** The transitions the user made or imported, one per pair of songs. iOS has none. */
interface MixLibrary {
    /** Reads a mix file, or a Spotify mix export. Nothing is saved yet. */
    fun read(text: String): MixImport

    /** Saves [file]'s mixes; the ones that would change a saved mix only with [replace]. */
    fun save(file: MixImport, replace: Boolean)

    /** All saved mixes as a file, or only [pair]'s; null when there are none. [names]: a song's title and artist. */
    suspend fun export(pair: SongPair? = null, names: suspend (videoId: String) -> Pair<String, String>?): String?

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
