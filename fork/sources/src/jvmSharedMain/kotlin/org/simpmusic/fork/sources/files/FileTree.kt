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
