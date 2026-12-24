/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.files

import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.simpmusic.fork.sources.tags.AudioTags
import java.io.File
import java.io.IOException

/** A music file as the last scan saw it. */
@Serializable
internal data class FileRecord(
    val path: String,
    val size: Long? = null,
    val modifiedMs: Long? = null,
    val etag: String? = null,
    /** The album's picture and the song's `.lrc` file, when they lie beside it. */
    val cover: String? = null,
    val lyrics: String? = null,
    /** Null until they were read. */
    val tags: AudioTags? = null,
) {
    /** Changes with the file, so nothing old is taken from a cache. */
    val stamp: String get() = "$size-$modifiedMs-${etag.hashCode()}"

    fun isSameFileAs(other: FileRecord): Boolean = path == other.path && stamp == other.stamp
}

/** Keeps the records between app starts, so that only changed files are read again. */
internal class FileIndex(private val file: File) {
    @Serializable
    private class Content(val version: Int = 0, val files: List<FileRecord>)

    /** Empty when there is none, or one that this version can't use: the next scan makes a new one. */
    fun load(): List<FileRecord> = try {
        JSON.decodeFromString(Content.serializer(), file.readText()).let {
            when (it.version) {
                VERSION -> it.files
                // Version 1 made up a length for these.
                1 -> it.files.map { file -> if (file.path.extension() in setOf("aac", "dff", "dsf", "wma")) file.copy(tags = null) else file }
                else -> emptyList()
            }
        }
    } catch (_: IOException) {
        emptyList()
    } catch (_: SerializationException) {
        emptyList()
    }

    fun save(files: Collection<FileRecord>) =
        file.replaceWith(JSON.encodeToString(Content.serializer(), Content(VERSION, files.toList())))

    private companion object {
        /** Raise it when tags are read differently, so that old ones are read again. */
        const val VERSION = 2
        val JSON = Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }
    }
}
