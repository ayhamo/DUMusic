package com.maxrave.simpmusic.expect

import android.content.Context
import com.eygraber.uri.Uri
import com.eygraber.uri.toAndroidUri
import org.koin.mp.KoinPlatform.getKoin

actual suspend fun writePickedFile(uri: Uri, text: String) {
    val context: Context = getKoin().get()
    val out = context.contentResolver.openOutputStream(uri.toAndroidUri(), "wt") ?: error("Cannot open $uri")
    out.use { it.write(text.encodeToByteArray()) }
}
