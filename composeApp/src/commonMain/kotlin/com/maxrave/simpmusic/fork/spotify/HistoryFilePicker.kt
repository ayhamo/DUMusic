package com.maxrave.simpmusic.fork.spotify

import androidx.compose.runtime.Composable

/** Returns a function that lets the user pick one or more files. [onPicked] gets content addresses on Android and paths on the PC. */
@Composable
internal expect fun historyFilePicker(onPicked: (List<String>) -> Unit): () -> Unit
