/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.simpmusic.expect

import com.eygraber.uri.Uri
import java.io.File

actual suspend fun writePickedFile(uri: Uri, text: String) = File(uri.toString()).writeText(text)
