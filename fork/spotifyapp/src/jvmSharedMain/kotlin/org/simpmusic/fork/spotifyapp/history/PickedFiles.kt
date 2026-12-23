/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package org.simpmusic.fork.spotifyapp.history

import org.simpmusic.fork.spotify.history.DownloadFile

/** Opens what the file picker gave: a path on the PC, a content address on Android. */
fun interface PickedFiles {
    fun open(uri: String): DownloadFile
}
