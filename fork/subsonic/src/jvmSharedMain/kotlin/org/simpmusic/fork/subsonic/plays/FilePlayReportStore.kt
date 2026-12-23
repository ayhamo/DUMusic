/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.subsonic.plays

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import org.simpmusic.fork.subsonic.json.SubsonicJson
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Keeps the plays as JSON in [file]. */
class FilePlayReportStore(private val file: File) : PlayReportStore {
    private val serializer = ListSerializer(PlayReport.serializer())

    override suspend fun load(): List<PlayReport> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext emptyList()
        try {
            SubsonicJson.decodeFromString(serializer, file.readText())
        } catch (_: SerializationException) {
            emptyList() // damaged: new plays matter more than failing on it forever
        }
    }

    /** Written beside the file and moved over it, so a crash leaves the old list or the new one. */
    override suspend fun save(plays: List<PlayReport>) {
        withContext(Dispatchers.IO) {
            file.absoluteFile.parentFile?.mkdirs()
            val fresh = File(file.path + ".new")
            fresh.writeText(SubsonicJson.encodeToString(serializer, plays))
            Files.move(fresh.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }
    }
}
