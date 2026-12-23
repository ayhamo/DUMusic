package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

@Composable
actual fun OwnMusicSettings() = OwnSourcesGroup()

actual val ownMusicScreensModule: Module =
    module {
        viewModel { OwnSourcesViewModel(get()) }
        viewModel { AddSourceViewModel(get(), get()) }
    }
