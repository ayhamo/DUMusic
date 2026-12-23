/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.resolver

import okio.FileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.SYSTEM
import kotlin.concurrent.Volatile
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

/**
 * Small files InnerTubeX wants back in the next run: its player config, and the YouTube players it has
 * already solved (seconds of work on a phone). Without a folder, or when a file cannot be used,
 * everything still works and is only fetched again.
 */
internal class ResolverFiles(
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) {
    @Volatile
    var dir: String? = null

    private fun path(name: String): Path? = dir?.toPath()?.resolve("fork-resolver")?.resolve(name)

    private fun read(name: String): String? =
        path(name)?.let { path -> runCatching { fileSystem.read(path) { readUtf8() } }.getOrNull() }

    private fun write(
        name: String,
        value: String,
    ) {
        val path = path(name) ?: return
        runCatching {
            fileSystem.createDirectories(path.parent!!)
            // Moved into place, so a crash never leaves half a file.
            val part = path.parent!!.resolve("$name.part")
            fileSystem.write(part) { writeUtf8(value) }
            fileSystem.atomicMove(part, path)
        }
    }

    fun text(name: String): ReadWriteProperty<Any?, String> =
        object : ReadWriteProperty<Any?, String> {
            override fun getValue(
                thisRef: Any?,
                property: KProperty<*>,
            ): String = read(name).orEmpty()

            override fun setValue(
                thisRef: Any?,
                property: KProperty<*>,
                value: String,
            ) = write(name, value)
        }

    fun readPlayer(key: String): String? = read(playerName(key))

    fun writePlayer(
        key: String,
        value: String?,
    ) {
        val path = path(playerName(key)) ?: return
        if (value == null) {
            runCatching { fileSystem.delete(path) }
            return
        }
        write(playerName(key), value)
        // YouTube changes its player every few days, and each is megabytes.
        runCatching {
            fileSystem
                .list(path.parent!!)
                .filter { it.name.startsWith(PLAYER) }
                .sortedByDescending { fileSystem.metadata(it).lastModifiedAtMillis ?: 0 }
                .drop(KEPT_PLAYERS)
                .forEach { fileSystem.delete(it) }
        }
    }

    private fun playerName(key: String) = PLAYER + key.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private companion object {
        const val PLAYER = "player-"
        const val KEPT_PLAYERS = 3
    }
}
