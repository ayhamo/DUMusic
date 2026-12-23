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
