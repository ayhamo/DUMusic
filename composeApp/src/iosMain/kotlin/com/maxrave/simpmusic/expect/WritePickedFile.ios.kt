package com.maxrave.simpmusic.expect

import com.eygraber.uri.Uri

actual suspend fun writePickedFile(uri: Uri, text: String): Unit = error("Mix files are not on iOS")
