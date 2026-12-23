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
