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
