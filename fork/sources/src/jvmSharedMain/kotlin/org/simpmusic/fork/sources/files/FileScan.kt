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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.simpmusic.fork.sources.Scan
import org.simpmusic.fork.sources.ScanProgress
import org.simpmusic.fork.sources.ScanResult
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.library.SongLibrary
import org.simpmusic.fork.sources.tags.AudioTags
import org.simpmusic.fork.sources.tags.TagReader
import java.io.IOException

/** What is known at one moment. */
internal class Found(source: String, records: List<FileRecord>) {
    val byPath: Map<String, FileRecord> = records.associateBy { it.path }
    val covers: Set<String> by lazy { records.mapNotNullTo(HashSet()) { it.cover } }
    val library by lazy { SongLibrary(source, records.map { it.toSong(source) }) }
}

/**
 * Looks for music files. New ones show up at once under their file names; then the tags of new and
 * changed files are read, a part at a time. A scan that is stopped goes on from there next time.
 */
internal class FileScan(
    private val source: String,
    private val tree: FileTree,
    private val index: FileIndex,
    private val parallel: Int,
    override val changes: Flow<Unit>?,
) : Scan {
    override val progress = MutableStateFlow(ScanProgress())
    private val scanning = Mutex()
    private val loading = Mutex()

    @Volatile
    private var found: Found? = null

    suspend fun found(): Found = found ?: loading.withLock {
        found ?: withContext(Dispatchers.IO) { Found(source, index.load()) }.also { found = it }
    }

    override suspend fun run(): ScanResult = scanning.withLock {
        progress.value = ScanProgress(running = true)
        try {
            scan()
        } finally {
            progress.update { it.copy(running = false) }
        }
    }

    private suspend fun scan(): ScanResult {
        val before = found().byPath
        val walk = walk(tree, parallel)
        val records = LinkedHashMap<String, FileRecord>()
        for (file in walk.files) {
            val tags = before[file.path]?.takeIf { it.isSameFileAs(file) }?.tags
            records[file.path] = file.copy(tags = tags)
        }
        // What is in a folder that didn't answer isn't gone: the drive may only be unplugged.
        val skipped = walk.skipped.map { it.trimEnd('/') + "/" } // a whole drive, `E:/`, has the slash already
        before.values.filterTo(ArrayList()) { old -> skipped.any { old.path.startsWith(it) } }
            .forEach { records.putIfAbsent(it.path, it) }
        publish(records)
        val read = try {
            readTags(records)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                try {
                    index.save(records.values)
                } catch (_: IOException) {
                    // The songs are known until the app closes; the scan after that reads them again.
                }
            }
        }
        return ScanResult(records.size, read, walk.skipped)
    }

    private suspend fun readTags(records: MutableMap<String, FileRecord>): Int {
        val waiting = records.values.filter { it.tags == null }
        progress.value = ScanProgress(running = true, total = waiting.size)
        var read = 0
        for (part in waiting.chunked(PART)) {
            val tags = part.mapParallel(parallel) { file -> tagsOf(file).also { progress.update { it.copy(done = it.done + 1) } } }
            part.zip(tags).forEach { (file, tags) -> if (tags != null) records[file.path] = file.copy(tags = tags).also { read++ } }
            publish(records)
        }
        return read
    }

    /** Null when the file can't be read now, for instance while it is still being copied: the next scan tries again. */
    private suspend fun tagsOf(file: FileRecord): AudioTags? = try {
        runInterruptible(Dispatchers.IO) { tree.open(file.path).use { TagReader.read(it).tags() } }
    } catch (e: IOException) {
        if (e is SourceException && e.isAboutTheWholeSource) throw e
        null
    }

    private fun publish(records: Map<String, FileRecord>) {
        found = Found(source, records.values.toList())
    }

    private companion object {
        const val PART = 200
    }
}
