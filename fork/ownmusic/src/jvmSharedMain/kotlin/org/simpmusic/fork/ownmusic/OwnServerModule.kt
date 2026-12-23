package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.OwnMusicLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.koin.core.module.Module
import org.koin.dsl.module
import java.io.File

/** What goes back to the servers: hearts, plays, playlists. */
internal val ownServerModule: Module = module {
    single { OwnHearts(get(), File(get<Platform>().folder, "hearts.txt")) }
    single<OwnMusicLink> { OwnLink(get(), get(), get<Platform>().networkBack, CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
}
