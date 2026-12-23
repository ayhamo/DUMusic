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

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.simpmusic.fork.sources.Problem
import org.simpmusic.fork.sources.SourceException

/** Every song file in the tree, without its tags. Folders that couldn't be listed are in [skipped]. */
internal class Walk(val files: List<FileRecord>, val skipped: List<String>)

/** Lists the tree level by level, [parallel] folders at once: a network drive answers each in its own time. */
internal suspend fun walk(tree: FileTree, parallel: Int): Walk {
    val files = LinkedHashMap<String, FileRecord>()
    val skipped = mutableListOf<String>()
    var level = tree.roots.map { Folder(it, cover = null) }
    var depth = 0
    while (level.isNotEmpty() && depth++ < MAX_DEPTH) {
        val lists = level.mapParallel(parallel) { folder ->
            try {
                runInterruptible(Dispatchers.IO) { tree.list(folder.path) }
            } catch (e: SourceException) {
                if (folder.path.isEmpty() || e.isAboutTheWholeSource) throw e
                null
            }
        }
        level = level.zip(lists).flatMap { (folder, entries) ->
            if (entries == null) skipped += folder.path
            val useful = entries.orEmpty().filterNot { isJunk(it.path) }
            val (folders, plain) = useful.partition { it.isFolder }
            val cover = coverAmong(plain.map { it.path }) ?: folder.cover
            songsOf(plain, cover).associateByTo(files) { it.path }
            folders.map { Folder(it.path, cover.takeIf { _ -> discOfFolder(it.path) != null }) }
        }
    }
    return Walk(files.values.toList(), skipped)
}

/** [cover] is the album's, from the folder above. */
private class Folder(val path: String, val cover: String?)

private fun songsOf(entries: List<TreeEntry>, cover: String?): List<FileRecord> {
    val lyrics = entries.filter { it.path.extension() == "lrc" }.associate { it.path.withoutExtension().lowercase() to it.path }
    return entries.filter { isAudioFile(it.path) }.map {
        FileRecord(it.path, it.size, it.modifiedMs, it.etag, cover, lyrics[it.path.withoutExtension().lowercase()])
    }
}

/** No use trying the other files: they would fail the same way, each after its own timeout. */
internal val SourceException.isAboutTheWholeSource: Boolean
    get() = problem == Problem.Unreachable || problem == Problem.Login || problem == Problem.Permission

internal suspend fun <A, B> List<A>.mapParallel(limit: Int, change: suspend (A) -> B): List<B> = coroutineScope {
    val free = Semaphore(limit)
    map { async { free.withPermit { change(it) } } }.awaitAll()
}

/** Deeper than anyone sorts music, and an end for folders that contain themselves. */
private const val MAX_DEPTH = 40
