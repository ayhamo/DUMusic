/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork

import com.maxrave.simpmusic.BuildKonfig
import org.koin.dsl.module
import org.simpmusic.fork.portable.desktopUpdater

/** Empty when there is nothing to update from. */
val updaterModule =
    module {
        desktopUpdater(BuildKonfig.forkUpdateAddress, BuildKonfig.versionCode)?.let { updater -> single { updater } }
    }
