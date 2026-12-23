/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import kotlinx.coroutines.runBlocking
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase
import java.io.File
import kotlin.io.path.createTempDirectory

/** Runs [test] with a folder and a database in it, and removes both. */
fun withDatabase(test: suspend (SpotifyDatabase, File) -> Unit) {
    val folder = createTempDirectory("spotify").toFile()
    val database = SpotifyDatabase(File(folder, "spotify.db"))
    try {
        runBlocking { test(database, folder) }
    } finally {
        runBlocking { database.close() }
        folder.deleteRecursively()
    }
}
