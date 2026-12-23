/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.addons

import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** `AddonSettings` and `AddonPlayback` come from the platform's player module, and are missing where addons aren't offered. */
val addonsModule =
    module {
        viewModel { AddonsViewModel(getOrNull(), getOrNull()) }
    }
