package com.maxrave.simpmusic.fork.spotify

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable

@Composable
internal actual fun historyFilePicker(onPicked: (List<String>) -> Unit): () -> Unit {
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) onPicked(uris.map { it.toString() })
        }
    // Any type: not every app that offers files knows what a zip or json is.
    return { launcher.launch(arrayOf("*/*")) }
}
