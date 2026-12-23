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
