/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
