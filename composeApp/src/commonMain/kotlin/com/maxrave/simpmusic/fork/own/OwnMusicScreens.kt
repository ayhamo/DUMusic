package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable
import org.koin.core.module.Module

/*
 * Where the shared screens reach the user's own music. Android and the PC fill these in (source set
 * ownMusicMain); on iOS, which has no such sources, they are empty.
 */

/** Settings, "Your music": the sources, and adding one. */
@Composable
expect fun OwnMusicSettings()

expect val ownMusicScreensModule: Module
