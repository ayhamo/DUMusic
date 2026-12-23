/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons

/** The YouTube Music song an addon copy is wanted for. */
data class Song(
    /** The video id: what refusals are remembered by. */
    val id: String,
    val title: String,
    val artist: String = "",
    /** Null or 0 when not known. */
    val durationSec: Double? = null,
    val album: String? = null,
    val explicit: Boolean? = null,
    val isVideo: Boolean = false,
    /** Only when the app already knows it (a lyrics lookup, say). YouTube Music never says it. */
    val isrc: String? = null,
)
