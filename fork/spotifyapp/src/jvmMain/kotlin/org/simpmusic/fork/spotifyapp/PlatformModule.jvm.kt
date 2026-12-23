/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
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
