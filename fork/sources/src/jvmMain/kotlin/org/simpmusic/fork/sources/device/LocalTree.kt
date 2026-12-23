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
package org.simpmusic.fork.sources.device

import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.files.FileTree
import org.simpmusic.fork.sources.files.TreeEntry
import org.simpmusic.fork.sources.media.ChannelReader
import org.simpmusic.fork.sources.media.MediaLocation
import org.simpmusic.fork.sources.media.RangeReader
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.AccessDeniedException
import java.nio.file.DirectoryIteratorException
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.attribute.BasicFileAttributes

/** The chosen folders of this PC. Paths are whole ones, with `/` on Windows too. */
internal class LocalTree(folders: List<String>) : FileTree {
    /** A folder inside another chosen one is already in that. */
    override val roots: List<String> = folders.map { Paths.get(it).toAbsolutePath().normalize() }.distinct()
        .let { all -> all.filter { one -> all.none { it != one && one.startsWith(it) } } }
        .map { it.text() }

    override fun list(folder: String): List<TreeEntry> = readingFiles {
        val here = Paths.get(folder)
        Files.newDirectoryStream(here).use { files -> files.mapNotNull { entry(here, it) } }
    }

    /** Null for what vanished meanwhile, and for a link that leads back to a folder around it, which has no end. */
    private fun entry(folder: Path, file: Path): TreeEntry? = try {
        val attributes = Files.readAttributes(file, BasicFileAttributes::class.java)
        when {
            !attributes.isDirectory -> TreeEntry(file.text(), isFolder = false, attributes.size(), attributes.lastModifiedTime().toMillis())
            folder.toRealPath().startsWith(file.toRealPath()) -> null
            else -> TreeEntry(file.text(), isFolder = true)
        }
    } catch (_: IOException) {
        null
    }

    override fun open(path: String): RangeReader = readingFiles { ChannelReader(FileChannel.open(Paths.get(path))) }

    /** Not `Path.toUri()`: that puts the server of `\\nas\music` where a [java.io.File] doesn't accept one. */
    override fun location(path: String, cacheKey: String) = MediaLocation.Local(Paths.get(path).toFile().toURI().toString(), cacheKey)

    private fun Path.text(): String = toString().replace(fileSystem.separator, "/")
}

internal inline fun <T> readingFiles(action: () -> T): T = try {
    action()
} catch (e: NoSuchFileException) {
    throw SourceException(Problem.NotFound, "That file or folder isn't there. Is its drive connected?", e.javaClass.simpleName)
} catch (e: AccessDeniedException) {
    throw SourceException(Problem.NotAllowed, "This app may not open that file or folder", e.javaClass.simpleName)
} catch (e: IOException) {
    throw SourceException(Problem.Server, "That file or folder can't be read", e.javaClass.simpleName)
} catch (e: DirectoryIteratorException) { // the drive was pulled out in the middle of a folder; no IOException
    throw SourceException(Problem.Server, "That file or folder can't be read", e.javaClass.simpleName)
}
