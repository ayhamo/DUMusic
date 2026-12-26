/*
 * DUMusic, based on SimpMusic (https://github.com/maxrave-dev/SimpMusic)
 * Copyright (C) 2026 the DUMusic authors
 *
 * Licensed under the GNU General Public License v3.0 with the additional terms in
 * SimpMusic's LICENSE. See LICENSE and NOTICES.md.
 */
package com.maxrave.fork.canvas

import com.maxrave.ktorext.network.applyAppNetwork
import okhttp3.OkHttpClient
import java.io.File

/** Both PC apps keep their loops in one place under [appFolder]. */
fun desktopVideoLoops(appFolder: File): VideoLoops =
    LoopMaker(File(appFolder, "video-loops"), OkHttpClient.Builder().applyAppNetwork().build(), DesktopPictureReader)
