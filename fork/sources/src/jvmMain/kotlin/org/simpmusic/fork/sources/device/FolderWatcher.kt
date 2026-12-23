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

import com.sun.nio.file.ExtendedWatchEventModifier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runInterruptible
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_DELETE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.WatchKey
import java.nio.file.WatchService
import java.nio.file.attribute.BasicFileAttributes
import java.util.Locale

/**
 * Emits when something in [folders] changed and it has been quiet for [settleMs]: copying an album is
 * hundreds of changes, and one scan is enough for them. What changed isn't said, the scan finds that out.
 */
@OptIn(FlowPreview::class)
internal fun folderChanges(folders: List<String>, settleMs: Long = 1_500): Flow<Unit> = flow {
    val roots = folders.map { Paths.get(it) }.filter { Files.isDirectory(it) }
    if (roots.isEmpty()) return@flow
    roots.first().fileSystem.newWatchService().use { service ->
        val watch = Watch(service)
        roots.forEach(watch::add)
        while (true) {
            watch.next()
            emit(Unit)
        }
    }
}.catch { e ->
    if (e !is IOException) throw e
    // Then nobody tells of changes, and only the scan at the next start finds them.
}.debounce(settleMs).flowOn(Dispatchers.IO)

private class Watch(private val service: WatchService) {
    /** Windows can watch a folder with everything below it. Elsewhere each folder is watched by itself, new ones too. */
    private val wholeTree = System.getProperty("os.name").lowercase(Locale.ROOT).startsWith("windows")

    fun add(folder: Path) {
        if (!wholeTree) {
            Files.walkFileTree(folder, eachFolder)
            return
        }
        try {
            register(folder)
        } catch (_: IOException) {
            // Some network drives can't tell of changes; the other folders still do.
        }
    }

    /** Waits for changes. Too many at once ("overflow") come without saying what, which is a change like any other. */
    suspend fun next() {
        val key = runInterruptible { service.take() }
        for (event in key.pollEvents()) {
            val name = event.context() as? Path ?: continue
            val path = (key.watchable() as Path).resolve(name)
            if (!wholeTree && event.kind() == ENTRY_CREATE && Files.isDirectory(path)) add(path)
        }
        key.reset()
    }

    private fun register(folder: Path): WatchKey {
        val kinds = arrayOf(ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY)
        return if (wholeTree) folder.register(service, kinds, ExtendedWatchEventModifier.FILE_TREE) else folder.register(service, *kinds)
    }

    private val eachFolder = object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(folder: Path, attributes: BasicFileAttributes): FileVisitResult {
            try {
                register(folder)
            } catch (_: IOException) {
                return FileVisitResult.SKIP_SUBTREE // deleted meanwhile
            }
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, e: IOException) = FileVisitResult.SKIP_SUBTREE
    }
}
