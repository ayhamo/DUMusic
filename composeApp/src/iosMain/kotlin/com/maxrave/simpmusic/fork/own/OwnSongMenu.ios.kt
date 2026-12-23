package com.maxrave.simpmusic.fork.own

import androidx.compose.runtime.Composable

@Composable
actual fun OwnSongMenu(
    videoId: String,
    onDone: () -> Unit,
) = Unit

@Composable
actual fun ownSongHasRadio(videoId: String): Boolean = false
