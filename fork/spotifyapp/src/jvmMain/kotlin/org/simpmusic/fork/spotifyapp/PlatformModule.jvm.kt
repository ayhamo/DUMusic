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

import com.maxrave.data.io.getHomeFolderPath
import org.koin.core.module.Module
import org.koin.dsl.module
import org.simpmusic.fork.spotify.history.DownloadFile
import org.simpmusic.fork.spotifyapp.history.PickedFiles
import org.simpmusic.fork.spotifyapp.jobs.Alarm
import org.simpmusic.fork.spotifyapp.jobs.Jobs
import org.simpmusic.fork.spotifyapp.store.SpotifyDatabase
import java.io.File

internal actual val platformModule: Module = module {
    single { SpotifyDatabase(File(getHomeFolderPath(listOf(".simpmusic")), "fork_spotify.db")) }
    single { PickedFiles { path -> File(path).let { DownloadFile(it.name, it::inputStream) } } }
    single<Alarm>(createdAtStart = true) { TimerAlarm(get(), get(SpotifyScope)) { get<Jobs>().run(it) }.also { it.start() } }
}
