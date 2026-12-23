package org.simpmusic.fork.spotifyapp.history

import org.simpmusic.fork.spotify.history.DownloadFile

/** Opens what the file picker gave: a path on the PC, a content address on Android. */
fun interface PickedFiles {
    fun open(uri: String): DownloadFile
}
