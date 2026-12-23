/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.koin.core.module.Module
import org.koin.dsl.module
import org.simpmusic.fork.spotify.history.DownloadFile
import org.simpmusic.fork.spotifyapp.history.PickedFiles
import org.simpmusic.fork.spotifyapp.jobs.Alarm
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase
import java.io.IOException
import java.io.InputStream

internal actual val platformModule: Module = module {
    single { SpotifyDatabase(get<Context>().getDatabasePath("fork_spotify.db")) }
    single { PickedFiles { get<Context>().download(Uri.parse(it)) } }
    single<Alarm> { WorkAlarm(get()) }
}

private fun Context.download(uri: Uri): DownloadFile {
    val name = try {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    } catch (_: RuntimeException) {
        null // any app can offer files, and not every one does it well
    }
    return DownloadFile(name ?: uri.lastPathSegment.orEmpty()) { open(uri) }
}

private fun Context.open(uri: Uri): InputStream = try {
    contentResolver.openInputStream(uri)
} catch (e: SecurityException) {
    throw IOException(e)
} ?: throw IOException("the file is gone")
