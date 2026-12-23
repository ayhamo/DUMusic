/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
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
