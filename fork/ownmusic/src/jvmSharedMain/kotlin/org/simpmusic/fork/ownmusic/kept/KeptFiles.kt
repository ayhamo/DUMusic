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
package org.simpmusic.fork.ownmusic.kept

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.simpmusic.fork.sources.model.SourceKey
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Whole files in one folder. A file only gets its name once it is complete, so being there is all the
 * proof needed and nothing has to be written down: the name says whose it is and which version.
 */
class KeptFiles(private val folder: File) {
    data class Entry(val file: File, val version: String, val bytes: Long)

    private val names = ConcurrentHashMap<SourceKey, String>()
    private val index = MutableStateFlow(load())

    /** By the first part of their names, see [nameOf]. */
    val all: StateFlow<Map<String, Entry>> = index.asStateFlow()

    val bytes: Long get() = index.value.values.sumOf { it.bytes }

    fun find(key: SourceKey): Entry? = index.value[nameOf(key)]

    /** [find], once it is sure that nobody deleted the file behind the app's back. */
    fun findOnDisk(key: SourceKey): Entry? {
        val entry = find(key) ?: return null
        if (entry.file.length() == entry.bytes) return entry
        index.update { it - nameOf(key) }
        return null
    }

    fun nameOf(key: SourceKey): String = names.getOrPut(key) { hash(key.toString()) }

    /** Where to put version [version] of [key]; call [added] when it is there. */
    fun place(key: SourceKey, version: String, extension: String?): File {
        val ending = extension?.lowercase()?.takeIf { it.length in 1..5 && it.all { c -> c in 'a'..'z' || c in '0'..'9' } } ?: "bin"
        return File(folder.apply { mkdirs() }, "${nameOf(key)}-${hash(version)}.$ending")
    }

    fun added(file: File) {
        val (name, entry) = entry(file) ?: return
        val before = index.value[name]
        index.update { it + (name to entry) }
        if (before != null && before.file != file) before.file.delete()
    }

    /** Deletes everything whose name isn't [needed]. A file that is just being played may stay until the next time. */
    fun keepOnly(needed: Set<String>) {
        index.update { old -> old.filterKeys { it in needed } }
        val known = index.value.values.mapTo(HashSet()) { it.file.name }
        folder.listFiles().orEmpty().forEach { if (it.name !in known && !it.name.endsWith(PART)) it.delete() }
    }

    private fun load(): Map<String, Entry> {
        val files = folder.listFiles().orEmpty()
        files.filter { it.name.endsWith(PART) }.forEach { it.delete() }
        return files.filterNot { it.name.endsWith(PART) }.sortedBy { it.lastModified() }.mapNotNull(::entry).toMap()
    }

    private fun entry(file: File): Pair<String, Entry>? {
        val parts = file.name.substringBeforeLast('.').split('-')
        val bytes = file.length()
        return if (parts.size == 2 && bytes > 0) parts[0] to Entry(file, parts[1], bytes) else null
    }

    companion object {
        internal const val PART = ".part"

        internal fun hash(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.encodeToByteArray()).take(16).joinToString("") { "%02x".format(it) }
    }
}
