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
