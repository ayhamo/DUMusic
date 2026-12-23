/*
 * MusicFork, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the MusicFork authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.ktorext.network.applyAppNetwork
import okhttp3.OkHttpClient
import java.io.File

fun desktopVideoLoops(
    folder: File,
    reader: PictureReader,
): VideoLoops = LoopMaker(folder, OkHttpClient.Builder().applyAppNetwork().build(), reader)
