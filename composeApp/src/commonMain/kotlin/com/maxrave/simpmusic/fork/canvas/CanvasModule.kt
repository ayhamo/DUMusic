/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import com.maxrave.fork.canvas.CanvasTools
import com.maxrave.fork.canvas.VideoLoops
import com.maxrave.simpmusic.Platform
import com.maxrave.simpmusic.expect.isOnUnmeteredNetwork
import com.maxrave.simpmusic.getPlatform
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Null where the platform has no loop maker. */
expect fun createVideoLoops(): VideoLoops?

val canvasModule =
    module {
        single {
            CanvasTools(get(), get(), get(), get(), createVideoLoops()) { getPlatform() == Platform.Desktop || isOnUnmeteredNetwork() }
        }
        single { get<CanvasTools>().settings }
        single { get<CanvasTools>().canvas }
        single { get<CanvasTools>().bestParts }
        single { get<CanvasTools>().playing }
        viewModel { CanvasSettingsViewModel(get(), get()) }
        viewModel { SongCanvasViewModel(get(), get(), get()) }
    }
