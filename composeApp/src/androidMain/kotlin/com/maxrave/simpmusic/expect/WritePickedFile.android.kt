/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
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
