/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.sources.files

import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Written beside the file and moved over it, so a crash leaves the old text or the new one, never half of it. */
fun File.replaceWith(text: String) {
    absoluteFile.parentFile?.mkdirs()
    val fresh = File("$path.new")
    fresh.writeText(text)
    Files.move(fresh.toPath(), toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
