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

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.files.FileTree
import org.simpmusic.fork.sources.files.TreeEntry
import org.simpmusic.fork.sources.files.inFolder
import org.simpmusic.fork.sources.http.networkFailure
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.RangeReader
import java.io.IOException

/**
 * [folder] of a share, over one connection that everything uses together.
 *
 * Servers close idle connections, so when one turns out to be gone, the call is made once more on a new
 * one. A "no" from the server is never retried: a wrong password sent again and again locks accounts.
 */
internal class SmbTree(private val folder: String, private val connect: () -> SmbShare) : FileTree {
    private var share: SmbShare? = null

    override fun list(folder: String): List<TreeEntry> = withShare { share ->
        share.list(full(folder)).filterNot { it.name == "." || it.name == ".." }
            .map { TreeEntry(folder.inFolder(it.name), it.isFolder, it.size.takeIf { _ -> !it.isFolder }, it.modifiedMs) }
    }

    override fun open(path: String): RangeReader = SmbReader(path)

    override fun location(path: String, cacheKey: String) = MediaLocation.Reader(cacheKey) { open(path) }

    @Synchronized
    override fun close() {
        try {
            share?.close()
        } catch (_: IOException) {
            // It was gone already.
        }
        share = null
    }

    private fun full(path: String): String = if (path.isEmpty()) folder else folder.inFolder(path)

    private fun <T> withShare(action: (SmbShare) -> T): T {
        val first = try {
            current()
        } catch (e: IOException) {
            throw networkFailure(e)
        }
        return try {
            action(first)
        } catch (e: SourceException) {
            throw e
        } catch (_: IOException) {
            drop(first)
            try {
                action(current())
            } catch (e: IOException) {
                throw networkFailure(e)
            }
        }
    }

    @Synchronized
    private fun current(): SmbShare = share ?: connect().also { share = it }

    /** Unless another thread has already replaced it. */
    @Synchronized
    private fun drop(broken: SmbShare) {
        if (share === broken) close()
    }

    /** Has a handle of its own, so that a song playing and a cover loading don't disturb each other. */
    private inner class SmbReader(private val path: String) : RangeReader {
        private var handle = openHandle()
        override val length: Long = handle.length

        override fun read(position: Long, buffer: ByteArray, offset: Int, count: Int): Int {
            if (position >= length) return -1
            val size = minOf(count.toLong(), length - position).toInt()
            return try {
                handle.read(position, buffer, offset, size)
            } catch (e: SourceException) {
                throw e
            } catch (_: IOException) {
                reopen()
                try {
                    handle.read(position, buffer, offset, size)
                } catch (e: IOException) {
                    throw networkFailure(e)
                }
            }
        }

        private fun reopen() {
            close()
            handle = openHandle()
            if (handle.length != length) throw SourceException(Problem.Server, "The file was changed while it was read")
        }

        private fun openHandle(): SmbHandle = withShare { it.open(full(path)) }

        override fun close() {
            try {
                handle.close()
            } catch (_: IOException) {
                // Its connection is gone, and the handle with it.
            }
        }
    }
}
