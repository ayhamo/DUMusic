/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.files

import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.RangeReader
import java.io.Closeable

/**
 * Folders and files, wherever they are. Paths use `/` and don't end with one; "" is the top.
 * Every call blocks, may be made from several threads at once, and fails with a
 * [org.simpmusic.fork.sources.SourceException].
 */
internal interface FileTree : Closeable {
    /** Where the music is. */
    val roots: List<String> get() = listOf("")

    fun list(folder: String): List<TreeEntry>

    fun open(path: String): RangeReader

    /** Where a player gets the file [path] from. */
    fun location(path: String, cacheKey: String): MediaLocation

    override fun close() {}
}

/** [size], [modifiedMs] and [etag] tell whether a file changed; null when the place doesn't say. */
internal data class TreeEntry(
    val path: String,
    val isFolder: Boolean,
    val size: Long? = null,
    val modifiedMs: Long? = null,
    val etag: String? = null,
)

internal fun String.fileName(): String = substringAfterLast('/')

internal fun String.folder(): String = substringBeforeLast('/', "")

internal fun String.inFolder(name: String): String = if (isEmpty()) name else "$this/$name"
