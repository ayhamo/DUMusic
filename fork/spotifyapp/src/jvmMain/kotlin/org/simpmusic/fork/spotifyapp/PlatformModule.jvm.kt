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
