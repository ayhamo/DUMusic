/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.fork.canvas

import com.maxrave.fork.canvas.VideoLoops
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** Null where the platform has no loop maker. */
expect fun createVideoLoops(): VideoLoops?

private class LoopMakerHolder {
    val loops: VideoLoops? by lazy { createVideoLoops() }
}

val canvasModule =
    module {
        single { LoopMakerHolder() }
        single { CanvasSettings(get()) }
        single { Chorus(get()) }
        single { SongCanvas(get(), get(), get(), get(), get(), get<LoopMakerHolder>().loops) }
        single { BestParts(get(), get(), get<LoopMakerHolder>().loops) }
        single { PlayingCanvas(get(), get(), get()) }
        viewModel { CanvasSettingsViewModel(get(), get()) }
        viewModel { SongCanvasViewModel(get(), get(), get()) }
    }
