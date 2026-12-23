/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.addons.check

/** What a file's own header says it is. Null: not said there. */
internal data class FileInfo(
    val codec: String? = null,
    val video: Boolean = false,
    val durationSec: Double? = null,
    val bitDepth: Int? = null,
    val sampleRate: Int? = null,
    val channels: Int? = null,
    val kbps: Int? = null,
)

internal sealed interface HeadRead {
    class Known(val info: FileInfo) : HeadRead

    /** The part that says it starts at this byte, counted from the start of the bytes read. */
    class Further(val offset: Long) : HeadRead

    /** Certainly no audio file. */
    class NotAudio(val why: String) : HeadRead

    data object Unknown : HeadRead
}
