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
