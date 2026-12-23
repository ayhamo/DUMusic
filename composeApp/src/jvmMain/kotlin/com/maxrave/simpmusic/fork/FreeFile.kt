/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import java.io.File

/** This file, or the first of "name (2)", "name (3)" that isn't there yet. */
internal fun File.orNextFree(): File {
    if (!exists()) return this
    val ending = if (extension.isEmpty()) "" else ".$extension"
    return generateSequence(2) { it + 1 }.map { File(parentFile, "$nameWithoutExtension ($it)$ending") }.first { !it.exists() }
}
