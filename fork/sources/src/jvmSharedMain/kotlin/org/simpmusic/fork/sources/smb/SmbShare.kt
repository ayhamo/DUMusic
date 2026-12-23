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
package org.simpmusic.fork.sources.smb

import java.io.Closeable

/**
 * A connection to one share. Paths are from the share's top, with `/`. What the server answers no to
 * comes as a [org.simpmusic.fork.sources.SourceException]; any other [java.io.IOException] means the
 * connection is gone.
 */
internal interface SmbShare : Closeable {
    fun list(path: String): List<SmbFile>

    fun open(path: String): SmbHandle
}

internal class SmbFile(val name: String, val isFolder: Boolean, val size: Long, val modifiedMs: Long)

internal interface SmbHandle : Closeable {
    val length: Long

    /** Like [org.simpmusic.fork.sources.media.RangeReader.read]. */
    fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int
}
