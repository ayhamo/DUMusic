package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable
import org.koin.core.module.Module
import org.koin.dsl.module

@Composable
actual fun OwnMusicSettings() = Unit

actual val ownMusicScreensModule: Module = module {}
