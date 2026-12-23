package com.maxrave.simpmusic.fork.spotify

import androidx.compose.runtime.Composable

/** Nothing on iOS reads Spotify, so no screen asks for files there. */
@Composable
internal actual fun historyFilePicker(onPicked: (List<String>) -> Unit): () -> Unit = {}
