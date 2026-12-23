package com.maxrave.simpmusic.expect

import com.eygraber.uri.Uri
import java.io.File

actual suspend fun writePickedFile(uri: Uri, text: String) = File(uri.toString()).writeText(text)
