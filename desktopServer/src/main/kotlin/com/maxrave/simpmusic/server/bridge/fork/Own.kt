/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.server.bridge.fork

import com.maxrave.logger.Logger
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.AddSource
import org.simpmusic.fork.ownmusic.OwnBackground
import org.simpmusic.fork.ownmusic.OwnCovers
import org.simpmusic.fork.ownmusic.OwnMixes
import org.simpmusic.fork.ownmusic.OwnPlaylists
import org.simpmusic.fork.ownmusic.OwnSources
import org.simpmusic.fork.ownmusic.PlexSignInFactory
import org.simpmusic.fork.ownmusic.kept.KeptMusic
import org.simpmusic.fork.ownmusic.resume.ContinueElsewhere
import org.simpmusic.fork.sources.Sources
import org.simpmusic.fork.sources.model.SourceKey

/** The user's own music, for as long as the server runs. */
internal class Own(
    val sources: OwnSources,
    val songs: Sources,
    val covers: OwnCovers,
    val kept: KeptMusic,
    val playlists: OwnPlaylists,
    val mixes: OwnMixes,
    val elsewhere: ContinueElsewhere,
    background: OwnBackground,
    plex: PlexSignInFactory,
) {
    private val scope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.Default +
                CoroutineExceptionHandler { _, error -> Logger.e("DesktopServer", "Own music failed (${error.javaClass.simpleName})") },
        )

    /** The one form there is to add or change a source. */
    val adding = AddSource(sources, plex, scope)

    init {
        scope.launch { background.run() }
    }

    suspend fun createPlaylist(
        name: String,
        song: SourceKey,
    ) {
        playlists.create(name.trim(), song)
        sources.listsChanged()
    }

    /** Looks for what another device played last, each time the app comes to the front. */
    suspend fun look() {
        elsewhere.start()
        elsewhere.look()
    }
}
