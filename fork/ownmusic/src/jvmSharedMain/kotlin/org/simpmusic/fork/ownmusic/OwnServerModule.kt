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
package org.simpmusic.fork.ownmusic

import com.maxrave.domain.fork.OwnMusicLink
import com.maxrave.ktorext.network.AppNetwork
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.map
import org.koin.core.module.Module
import org.koin.dsl.module
import org.simpmusic.fork.ownmusic.kept.KeptView
import org.simpmusic.fork.ownmusic.kept.Link
import org.simpmusic.fork.sources.Sources
import java.io.File

/** What goes back to the servers: hearts, plays, playlists. */
internal val ownServerModule: Module = module {
    single { OwnHearts(get(), File(get<Platform>().folder, "hearts.txt")) }
    single { get<Sources>().let { sources -> KeptView(get(), ::isOffline).let { view -> OwnMixes { key -> sources.of(key)?.let(view::of) } } } }
    single { get<Sources>().let { sources -> OwnPlaylists { sources.of(it) } } }
    single<OwnMusicLink> {
        val networkBack = networkBack(get<Platform>().connection.link(), AppNetwork.settings.map { it.offlineOnly })
        OwnLink(get(), get(), get(), networkBack, background())
    }
}

/** Emits when the servers can be reached again: the device has a network and "Downloaded music only" is off. */
internal fun networkBack(link: Flow<Link>, offlineMode: Flow<Boolean>): Flow<Unit> =
    combine(link, offlineMode) { now, offline -> now != Link.None && !offline }.distinctUntilChanged().drop(1).filter { it }.map { }
