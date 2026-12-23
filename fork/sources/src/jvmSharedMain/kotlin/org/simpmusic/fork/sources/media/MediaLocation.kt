/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.media

/**
 * Where a player or image loader gets the bytes from.
 *
 * It can hold a login: never store, log or show one. [cacheKey] is safe, stays the same for the same
 * bytes, and is what to file a copy under.
 */
sealed class MediaLocation {
    abstract val cacheKey: String

    /** An address, and the headers every request to it needs. Don't send them to another host. */
    class Http(val url: String, val headers: Map<String, String>, override val cacheKey: String) : MediaLocation() {
        override fun toString() = "Http($cacheKey)"
    }

    /** A `file:` or `content:` address on this device. */
    class Local(val uri: String, override val cacheKey: String) : MediaLocation() {
        override fun toString() = "Local($cacheKey)"
    }

    /** Bytes no player can open by itself (SMB, a picture inside a file). [open] may block and is the reader's to close. */
    class Reader(override val cacheKey: String, val open: () -> RangeReader) : MediaLocation() {
        override fun toString() = "Reader($cacheKey)"
    }
}

sealed class StreamQuality {
    /** The file as it is: FLAC stays FLAC. */
    data object Original : StreamQuality()

    /** Converted by the server while it plays, for mobile data. [maxBitRate] is in kbit/s. */
    data class Converted(val maxBitRate: Int, val format: String = "opus") : StreamQuality()
}
