package com.maxrave.simpmusic.expect

import com.eygraber.uri.Uri

/** Writes [text] to the place chosen in a file saver. */
expect suspend fun writePickedFile(uri: Uri, text: String)
